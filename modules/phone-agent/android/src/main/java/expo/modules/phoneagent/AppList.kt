package expo.modules.phoneagent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Base64
import java.io.ByteArrayOutputStream

/** Las apps que tienen ícono en el teléfono, en orden alfabético. No incluye esta misma app. */
fun installedApps(context: Context): List<App> {
  val packages = context.packageManager
  val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
  return packages.queryIntentActivities(launchable, 0)
    .map { App(it.activityInfo.packageName, it.loadLabel(packages).toString()) }
    .filter { it.packageName != context.packageName }
    .distinctBy { it.packageName }
    .sortedBy { plain(it.label) }
}

/** El ícono de una app como imagen en texto, que es como lo muestra React Native. null si ya no está. */
fun iconOf(context: Context, packageName: String): String? {
  val icon = try {
    context.packageManager.getApplicationIcon(packageName)
  } catch (_: PackageManager.NameNotFoundException) {
    return null
  }
  val bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
  icon.setBounds(0, 0, ICON_SIZE, ICON_SIZE)
  icon.draw(Canvas(bitmap))
  val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
  return "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
}

private const val ICON_SIZE = 144
