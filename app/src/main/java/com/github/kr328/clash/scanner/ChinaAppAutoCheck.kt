package com.github.kr328.clash.scanner

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.store.PrivilegeStore
import com.github.kr328.clash.design.store.UiStore
import com.github.kr328.clash.privilege.client.PrivilegeSettingsClient
import com.github.kr328.clash.service.model.AccessControlMode
import com.github.kr328.clash.service.store.ServiceStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps the app selection lists up to date with newly installed Chinese
 * apps. Works around MIUI/HyperOS dropping PACKAGE_ADDED broadcasts to
 * manifest receivers by also registering at runtime and by catching up
 * on missed installs whenever the app starts.
 */
object ChinaAppAutoCheck {
    private const val TAG = "ChinaAppAutoCheck"
    private const val PREFS = "scanner_state"
    private const val KEY_PROCESSED = "processed_packages"

    fun handlePackageAdded(context: Context, pkg: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                processPackages(context, listOf(pkg), notify = true)
            } catch (e: Exception) {
                Log.e(TAG, "handlePackageAdded failed", e)
            }
        }
    }

    suspend fun catchUp(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                val installed = context.packageManager.getInstalledPackages(0)
                    .map { it.packageName }
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

                if (!prefs.contains(KEY_PROCESSED)) {
                    // First run: remember what is already installed without
                    // checking it, only future installs are handled.
                    if (installed.isNotEmpty()) {
                        prefs.edit().putStringSet(KEY_PROCESSED, installed.toSet()).apply()
                    }
                    return@withContext
                }

                val processed = prefs.getStringSet(KEY_PROCESSED, emptySet()) ?: emptySet()
                val fresh = installed - processed

                if (fresh.isNotEmpty()) {
                    Log.i(TAG, "catching up ${fresh.size} missed installs")
                    processPackages(context, fresh, notify = false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "catchUp failed", e)
            }
        }
    }

    private suspend fun processPackages(context: Context, pkgs: List<String>, notify: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val processed = (prefs.getStringSet(KEY_PROCESSED, emptySet()) ?: emptySet()).toMutableSet()
        val includeSystem = UiStore(context).chinaAppsIncludeSystem

        for (pkg in pkgs) {
            if (!processed.add(pkg)) {
                continue
            }

            val packageInfo = try {
                context.packageManager.getPackageInfo(pkg, 0)
            } catch (e: Exception) {
                continue
            }

            if (!includeSystem && ChinaAppScanner.isSystemApp(packageInfo)) {
                continue
            }

            if (!ChinaAppScanner.scanChinaPackage(context, packageInfo)) {
                Log.i(TAG, "$pkg is not a china app")
                continue
            }

            Log.i(TAG, "$pkg detected as china app, auto checking")

            if (autoCheck(context, pkg) && notify) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.china_app_auto_selected, pkg),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }

        prefs.edit().putStringSet(KEY_PROCESSED, processed).apply()
    }

    private fun autoCheck(context: Context, pkg: String): Boolean {
        var changed = false

        val privilegeStore = PrivilegeStore(context)
        if (pkg !in privilegeStore.packages) {
            privilegeStore.packages = privilegeStore.packages + pkg
            changed = true
        }

        val serviceStore = ServiceStore(context)
        if (serviceStore.accessControlMode == AccessControlMode.DenySelected &&
            pkg !in serviceStore.accessControlPackages
        ) {
            serviceStore.accessControlPackages = serviceStore.accessControlPackages + pkg
            changed = true
        }

        if (changed) {
            PrivilegeSettingsClient.sync()
        }

        return changed
    }
}
