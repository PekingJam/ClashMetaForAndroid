package com.github.kr328.clash

import android.Manifest.permission.BIND_VPN_SERVICE
import android.Manifest.permission.INTERNET
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.core.content.getSystemService
import com.github.kr328.clash.design.AccessControlDesign
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.model.AppInfo
import com.github.kr328.clash.design.store.PrivilegeStore
import com.github.kr328.clash.design.util.toAppInfo
import com.github.kr328.clash.privilege.client.PrivilegeSettingsClient
import com.github.kr328.clash.scanner.ChinaAppScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

class PrivilegeAppsActivity : BaseActivity<AccessControlDesign>() {
    private val vpnApps = mutableSetOf<String>()

    override suspend fun main() {
        val store = PrivilegeStore(this)

        val selected = withContext(Dispatchers.IO) {
            store.packages.toMutableSet()
        }

        defer {
            withContext(Dispatchers.IO) {
                val changed = selected != store.packages

                store.packages = selected

                if (changed) {
                    PrivilegeSettingsClient.sync()
                }
            }

            val risky = selected.intersect(vpnApps)

            if (risky.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@PrivilegeAppsActivity,
                        getString(
                            R.string.privilege_settings_risky_vpn_message_multi,
                            risky.joinToString(", "),
                        ),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }

        val design = AccessControlDesign(this, uiStore, selected)

        setContentDesign(design)

        design.requests.send(AccessControlDesign.Request.ReloadApps)

        while (isActive) {
            select<Unit> {
                events.onReceive {

                }
                design.requests.onReceive {
                    when (it) {
                        AccessControlDesign.Request.ReloadApps -> {
                            design.patchApps(loadApps(selected))
                        }

                        AccessControlDesign.Request.SelectAll -> {
                            val all = withContext(Dispatchers.Default) {
                                design.apps.map(AppInfo::packageName)
                            }

                            selected.clear()
                            selected.addAll(all)

                            design.rebindAll()
                        }

                        AccessControlDesign.Request.SelectNone -> {
                            selected.clear()

                            design.rebindAll()
                        }

                        AccessControlDesign.Request.SelectInvert -> {
                            val all = withContext(Dispatchers.Default) {
                                design.apps.map(AppInfo::packageName).toSet() - selected
                            }

                            selected.clear()
                            selected.addAll(all)

                            design.rebindAll()
                        }

                        AccessControlDesign.Request.SelectChina -> {
                            Toast.makeText(
                                this@PrivilegeAppsActivity,
                                getString(R.string.china_apps_scanning),
                                Toast.LENGTH_SHORT,
                            ).show()

                            val china = withContext(Dispatchers.Default) {
                                runCatching {
                                    ChinaAppScanner.scanAllChinaApps(
                                        this@PrivilegeAppsActivity,
                                        uiStore.chinaAppsIncludeSystem,
                                    )
                                }.getOrElse {
                                    emptySet()
                                }
                            }

                            selected.addAll(china)

                            design.rebindAll()

                            Toast.makeText(
                                this@PrivilegeAppsActivity,
                                getString(R.string.china_apps_selected, china.size),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }

                        AccessControlDesign.Request.Import -> {
                            val clipboard = getSystemService<ClipboardManager>()
                            val data = clipboard?.primaryClip

                            if (data != null && data.itemCount > 0) {
                                val packages = data.getItemAt(0).text.split("\n").toSet()
                                val all = design.apps.map(AppInfo::packageName).intersect(packages)

                                selected.clear()
                                selected.addAll(all)
                            }

                            design.rebindAll()
                        }

                        AccessControlDesign.Request.Export -> {
                            val clipboard = getSystemService<ClipboardManager>()

                            val data = ClipData.newPlainText(
                                "packages",
                                selected.joinToString("\n")
                            )

                            clipboard?.setPrimaryClip(data)
                        }
                    }
                }
            }
        }
    }

    private suspend fun loadApps(selected: Set<String>): List<AppInfo> =
        withContext(Dispatchers.IO) {
            val reverse = uiStore.accessControlReverse
            val sort = uiStore.accessControlSort
            val systemApp = uiStore.accessControlSystemApp

            val base = compareByDescending<AppInfo> { it.packageName in selected }
            val comparator = if (reverse) base.thenDescending(sort) else base.then(sort)

            val pm = packageManager
            val packages = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES)

            val risky = mutableSetOf<String>()

            val apps = packages.asSequence()
                .filter {
                    it.packageName != packageName
                }
                .filter {
                    it.applicationInfo != null
                }
                .filter {
                    it.requestedPermissions?.contains(INTERNET) == true || it.applicationInfo!!.uid < android.os.Process.FIRST_APPLICATION_UID
                }
                .filter {
                    systemApp || !it.isSystemApp
                }
                .map {
                    if (it.isVpnApp) {
                        risky.add(it.packageName)
                    }

                    it.toAppInfo(pm)
                }
                .sortedWith(comparator)
                .toList()

            vpnApps.clear()
            vpnApps.addAll(risky)

            apps
        }

    private val PackageInfo.isSystemApp: Boolean
        get() {
            return applicationInfo?.flags?.and(ApplicationInfo.FLAG_SYSTEM) != 0
        }

    private val PackageInfo.isVpnApp: Boolean
        get() {
            if (requestedPermissions?.contains(BIND_VPN_SERVICE) == true) {
                return true
            }

            return services?.any { it.permission == BIND_VPN_SERVICE } == true
        }
}
