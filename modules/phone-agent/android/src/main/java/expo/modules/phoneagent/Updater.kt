package expo.modules.phoneagent

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Busca, baja e instala versiones nuevas de esta app, solo desde las publicadas en su repo. */
class Updater(private val context: Context) {
  private val packages = context.packageManager

  /** La versión publicada, si es más nueva que esta. */
  fun check(): Release? {
    val connection = open("https://api.github.com/repos/${Release.REPO}/releases/latest")
    try {
      connection.setRequestProperty("Accept", "application/vnd.github+json")
      return when (val code = connection.responseCode) {
        200 -> Release.parse(connection.inputStream.bufferedReader().use { it.readText() })?.takeIf { it.build > installed().build }
        // Todavía no se ha publicado ninguna.
        404 -> null
        else -> throw IllegalStateException("GitHub respondió con un error ($code). Prueba más tarde.")
      }
    } catch (_: IOException) {
      throw IllegalStateException("No pude conectar con GitHub. Revisa el internet.")
    } finally {
      connection.disconnect()
    }
  }

  /** Baja la versión nueva y se la entrega a Android. Si sale bien, Android cierra la app para cambiarla. */
  fun install() {
    if (Runs.running) throw IllegalStateException("Hay una tarea en curso. Actualiza cuando termine.")
    if (!packages.canRequestPackageInstalls()) {
      val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
      context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      throw IllegalStateException("Permite que Ddive instale apps y toca Actualizar otra vez.")
    }
    val release = check() ?: throw IllegalStateException("Ya tienes la última versión.")
    val file = File(context.cacheDir, "ddive.apk")
    try {
      download(release, file)
      problemUpdating(installed(), read(file))?.let { throw IllegalStateException(it) }
      // Desde aquí no puede empezar una tarea: Android cierra la app en cualquier momento.
      if (!Runs.hold()) throw IllegalStateException("Hay una tarea en curso. Actualiza cuando termine.")
      try {
        handOver(file)
      } finally {
        Runs.release()
      }
    } finally {
      file.delete()
    }
  }

  private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 15_000
    readTimeout = 30_000
  }

  private fun download(release: Release, file: File) {
    val hash = MessageDigest.getInstance("SHA-256")
    val connection = open(release.url)
    try {
      if (connection.responseCode != 200) throw IllegalStateException("No pude bajar la versión nueva. Prueba más tarde.")
      connection.inputStream.use { input ->
        file.outputStream().use { output ->
          val buffer = ByteArray(64 * 1024)
          var total = 0L
          while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_BYTES) throw IllegalStateException("El archivo es demasiado grande.")
            hash.update(buffer, 0, count)
            output.write(buffer, 0, count)
          }
        }
      }
    } catch (_: IOException) {
      throw IllegalStateException("Se cortó la descarga. Prueba otra vez.")
    } finally {
      connection.disconnect()
    }
    if (release.sha256 != null && release.sha256 != hex(hash.digest())) {
      throw IllegalStateException("La descarga llegó dañada. Prueba otra vez.")
    }
  }

  private fun installed(): Signed =
    signed(packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES))

  private fun read(file: File): Signed? =
    packages.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES)?.let(::signed)

  private fun signed(info: PackageInfo): Signed {
    val signers = info.signingInfo?.apkContentsSigners.orEmpty()
      .map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }
    return Signed(info.packageName, info.longVersionCode, signers.toSet())
  }

  private fun handOver(file: File) {
    val installer = packages.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    params.setAppPackageName(context.packageName)
    // Una app puede actualizarse a sí misma sin preguntar cada vez, si Android lo acepta. Si no, pregunta.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    }
    val id = installer.createSession(params)
    val answer = CompletableFuture<String>()
    UpdateReceiver.answer = answer
    var finished = false
    try {
      installer.openSession(id).use { session ->
        session.openWrite("ddive", 0, file.length()).use { output ->
          file.inputStream().use { it.copyTo(output) }
          session.fsync(output)
        }
        val intent = Intent(context, UpdateReceiver::class.java)
        // Android le agrega el resultado a este aviso, por eso tiene que poder cambiarse. Solo llega a esta app.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val report = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
        session.commit(report.intentSender)
      }
      // Si sale bien, la app se cierra mientras espera aquí. Lo que llega es un fallo.
      val problem = answer.get(3, TimeUnit.MINUTES)
      finished = true
      if (problem.isNotEmpty()) throw IllegalStateException(problem)
    } catch (_: TimeoutException) {
      throw IllegalStateException("No se confirmó la instalación. Toca Actualizar para intentarlo otra vez.")
    } catch (error: ExecutionException) {
      throw IllegalStateException(error.message)
    } finally {
      UpdateReceiver.answer = null
      // Para que no se instale más tarde, en medio de una tarea.
      if (!finished) {
        try {
          installer.abandonSession(id)
        } catch (_: SecurityException) {
          // Ya no existía.
        }
      }
    }
  }

  private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

  private companion object {
    const val MAX_BYTES = 200L * 1024 * 1024
  }
}

/** Aquí avisa Android cómo va la instalación. */
class UpdateReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        // Android quiere que lo confirmes tú. Si ya no se está esperando, no se muestra.
        @Suppress("DEPRECATION")
        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        if (confirm != null && answer != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
      PackageInstaller.STATUS_SUCCESS -> answer?.complete("")
      PackageInstaller.STATUS_FAILURE_ABORTED -> answer?.complete("Cancelaste la instalación.")
      PackageInstaller.STATUS_FAILURE_BLOCKED -> answer?.complete("Android o Play Protect bloqueó la instalación.")
      PackageInstaller.STATUS_FAILURE_STORAGE -> answer?.complete("No hay espacio en el teléfono para la versión nueva.")
      else -> answer?.complete(
        "Android no pudo instalarla. ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty().take(160)}".trim()
      )
    }
  }

  companion object {
    @Volatile
    var answer: CompletableFuture<String>? = null
  }
}
