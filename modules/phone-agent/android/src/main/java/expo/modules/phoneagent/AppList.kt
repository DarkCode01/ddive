package expo.modules.phoneagent

import android.content.Context
import android.content.Intent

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
