package com.github.kr328.clash

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.github.kr328.clash.scanner.ChinaAppAutoCheck

/**
 * Delegates package additions to [ChinaAppAutoCheck]. Registered both in
 * the manifest and at runtime: MIUI/HyperOS silently drops PACKAGE_ADDED
 * broadcasts to manifest receivers, runtime registration of the live
 * process still receives them.
 */
class PackageChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i(TAG, "onReceive: action=${intent.action} data=${intent.data} replacing=${intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)}")

        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return

        val pkg = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return

        ChinaAppAutoCheck.handlePackageAdded(context, pkg)
    }

    private companion object {
        private const val TAG = "PackageChangeReceiver"
    }
}
