package com.github.kr328.clash

import androidx.activity.result.contract.ActivityResultContracts
import com.github.kr328.clash.common.util.intent
import com.github.kr328.clash.design.PrivilegeSettingsDesign
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.store.PrivilegeStore
import com.github.kr328.clash.privilege.XposedActivation
import com.github.kr328.clash.privilege.client.DetectionResult
import com.github.kr328.clash.privilege.client.HookModuleUpdateNotifier
import com.github.kr328.clash.privilege.client.HookStatusClient
import com.github.kr328.clash.privilege.client.PrivilegeSettingsClient
import com.github.kr328.clash.privilege.client.VpnDetectionTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PrivilegeSettingsActivity : BaseActivity<PrivilegeSettingsDesign>() {
    override suspend fun main() {
        val store = PrivilegeStore(this)
        val design = PrivilegeSettingsDesign(this, store)

        setContentDesign(design)

        suspend fun refreshStatus() {
            withContext(Dispatchers.IO) {
                HookStatusClient.refresh()
            }

            val status = HookStatusClient.status.value

            design.updateStatus(
                PrivilegeSettingsDesign.Status(
                    active = status?.active == true || XposedActivation.isActivated(this),
                    version = status?.version ?: 0,
                    pendingRestart = HookModuleUpdateNotifier.needsRestart(status),
                )
            )
        }

        refreshStatus()

        while (isActive) {
            select<Unit> {
                events.onReceive {

                }
                design.requests.onReceive {
                    when (it) {
                        PrivilegeSettingsDesign.Request.RefreshStatus -> {
                            refreshStatus()
                        }
                        PrivilegeSettingsDesign.Request.OpenLogs -> {
                            startActivity(HookLogActivity::class.intent)
                        }
                        PrivilegeSettingsDesign.Request.ManageApps -> {
                            startActivity(PrivilegeAppsActivity::class.intent)
                        }
                        PrivilegeSettingsDesign.Request.SaveSettings -> {
                            withContext(Dispatchers.IO) {
                                PrivilegeSettingsClient.sync()
                                HookModuleUpdateNotifier.sync(this@PrivilegeSettingsActivity)
                            }

                            refreshStatus()
                        }
                        PrivilegeSettingsDesign.Request.RunDetection -> {
                            val result = withContext(Dispatchers.Default) {
                                VpnDetectionTest.runDetection(this@PrivilegeSettingsActivity)
                            }

                            design.showMessage(
                                getString(R.string.privilege_settings_hide_test_result),
                                formatDetection(result),
                            )
                        }
                        PrivilegeSettingsDesign.Request.ExportDebug -> {
                            exportDebugInfo(design)
                        }
                        PrivilegeSettingsDesign.Request.RestartDevice -> {
                            restartDevice(design)
                        }
                    }
                }
            }
        }
    }

    private suspend fun exportDebugInfo(design: PrivilegeSettingsDesign) {
        val exportBase = File(cacheDir, "debug").apply {
            mkdirs()
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outZip = File(exportBase, "cmfa-privilege-debug-$timestamp.zip")

        val result = withContext(Dispatchers.IO) {
            PrivilegeSettingsClient.exportDebugInfo(outZip.absolutePath)
        }

        val failure = result.error

        if (failure != null) {
            design.showMessage(
                getString(R.string.error_title),
                getString(R.string.privilege_settings_export_debug_failed, failure),
            )

            return
        }

        val size = android.text.format.Formatter.formatFileSize(this, outZip.length())

        val save = design.requestConfirm(
            getString(R.string.privilege_settings_export_debug_complete),
            getString(R.string.privilege_settings_export_debug_message, size),
        )

        if (save) {
            val uri = startActivityForResult(
                ActivityResultContracts.CreateDocument("application/zip"),
                outZip.name,
            )

            if (uri != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { output ->
                            outZip.inputStream().use { it.copyTo(output) }
                        }
                    }
                }
            }
        }

        outZip.delete()
    }

    private suspend fun restartDevice(design: PrivilegeSettingsDesign) {
        val failure = withContext(Dispatchers.IO) {
            runCatching {
                val process = Runtime.getRuntime().exec(
                    arrayOf(
                        "su",
                        "-c",
                        "/system/bin/svc power reboot || /system/bin/reboot",
                    ),
                )

                val error = process.errorStream.bufferedReader().use { it.readText().trim() }

                process.inputStream.close()
                process.outputStream.close()
                process.errorStream.close()

                val code = process.waitFor()

                if (code == 0) {
                    null
                } else {
                    error.ifBlank { "exit=$code" }
                }
            }.getOrElse { it.message ?: "unknown" }
        }

        if (failure != null) {
            design.showMessage(
                getString(R.string.error_title),
                getString(R.string.privilege_module_restart_failed, failure),
            )
        }
    }

    private fun formatDetection(result: DetectionResult): String {
        val notDetected = getString(R.string.privilege_settings_hide_test_not_detected)

        fun list(items: List<String>): String {
            return if (items.isEmpty()) notDetected else items.joinToString(", ")
        }

        return buildString {
            append("Framework: ").append(list(result.frameworkDetected)).append('\n')
            append("Framework interfaces: ").append(list(result.frameworkInterfaces)).append('\n')
            append("Native: ").append(
                if (result.nativeDetected) {
                    result.nativeInterfaces.joinToString(", ")
                } else {
                    notDetected
                }
            ).append('\n')
            append("HTTP proxy: ").append(result.httpProxy ?: notDetected)
        }
    }
}
