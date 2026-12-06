package com.github.kr328.clash.design

import android.content.Context
import android.view.View
import com.github.kr328.clash.design.databinding.DesignPrivilegeSettingsBinding
import com.github.kr328.clash.design.preference.ClickablePreference
import com.github.kr328.clash.design.preference.NullableTextAdapter
import com.github.kr328.clash.design.preference.OnChangedListener
import com.github.kr328.clash.design.preference.clickable
import com.github.kr328.clash.design.preference.category
import com.github.kr328.clash.design.preference.editableText
import com.github.kr328.clash.design.preference.preferenceScreen
import com.github.kr328.clash.design.preference.switch
import com.github.kr328.clash.design.store.PrivilegeStore
import com.github.kr328.clash.design.util.applyFrom
import com.github.kr328.clash.design.util.bindAppBarElevation
import com.github.kr328.clash.design.util.layoutInflater
import com.github.kr328.clash.design.util.root
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.reflect.KMutableProperty0

class PrivilegeSettingsDesign(
    context: Context,
    private val store: PrivilegeStore,
) : Design<PrivilegeSettingsDesign.Request>(context) {
    enum class Request {
        RefreshStatus,
        OpenLogs,
        ExportDebug,
        ManageApps,
        RunDetection,
        RestartDevice,
        SaveSettings,
    }

    data class Status(
        val active: Boolean,
        val version: Int,
        val pendingRestart: Boolean,
    )

    private val binding = DesignPrivilegeSettingsBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    private var statusPreference: ClickablePreference? = null
    private var restartPreference: ClickablePreference? = null

    var hideEnabled: Boolean
        get() = store.enabled
        set(value) {
            store.enabled = value

            if (value) {
                // Hide from the app itself as well, so the built-in detection
                // test reflects the enabled behavior.
                val self = context.packageName

                if (self !in store.packages) {
                    store.packages = store.packages + self
                }
            }

            requests.trySend(Request.SaveSettings)
        }

    var interfaceRenameEnabled: Boolean
        get() = store.interfaceRenameEnabled
        set(value) {
            store.interfaceRenameEnabled = value

            requests.trySend(Request.SaveSettings)
        }

    var interfacePrefix: String?
        get() = store.interfacePrefix
        set(value) {
            if (value != null) {
                store.interfacePrefix = normalizePrefix(value)
            }

            requests.trySend(Request.SaveSettings)
        }

    fun updateStatus(status: Status) {
        launch(Dispatchers.Main) {
            statusPreference?.apply {
                title = context.getText(
                    if (status.active) {
                        R.string.privilege_module_status_active
                    } else {
                        R.string.privilege_module_status_inactive
                    }
                )

                summary = if (status.active) {
                    context.getString(R.string.privilege_module_status_version, status.version)
                } else {
                    null
                }
            }

            restartPreference?.enabled = status.pendingRestart
        }
    }

    suspend fun showMessage(title: CharSequence, message: CharSequence) {
        withContext(Dispatchers.Main) {
            MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(R.string.ok) { _, _ -> }
                .show()
        }
    }

    suspend fun requestConfirm(title: CharSequence, message: CharSequence): Boolean {
        return suspendCancellableCoroutine { ctx ->
            val dialog = MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(R.string.ok) { _, _ -> ctx.resume(true) }
                .setNegativeButton(R.string.cancel) { _, _ -> }
                .show()

            dialog.setOnDismissListener {
                if (!ctx.isCompleted) {
                    ctx.resume(false)
                }
            }

            ctx.invokeOnCancellation {
                dialog.dismiss()
            }
        }
    }

    init {
        binding.self = this

        binding.activityBarLayout.applyFrom(context)

        binding.scrollRoot.bindAppBarElevation(binding.activityBarLayout)

        val hideEnabledRef: KMutableProperty0<Boolean> = this::hideEnabled
        val renameEnabledRef: KMutableProperty0<Boolean> = this::interfaceRenameEnabled
        val prefixRef: KMutableProperty0<String?> = this::interfacePrefix

        val screen = preferenceScreen(context) {
            category(R.string.privilege_module_title)

            statusPreference = clickable(R.string.privilege_module_status_inactive) {
                clicked {
                    requests.trySend(Request.RefreshStatus)
                }
            }

            clickable(R.string.privilege_settings_view_logs) {
                clicked {
                    requests.trySend(Request.OpenLogs)
                }
            }

            clickable(R.string.privilege_settings_export_debug) {
                clicked {
                    requests.trySend(Request.ExportDebug)
                }
            }

            restartPreference = clickable(R.string.privilege_module_restart_action) {
                clicked {
                    requests.trySend(Request.RestartDevice)
                }
            }

            category(R.string.privilege_settings_hide_title)

            switch(
                value = hideEnabledRef,
                title = R.string.privilege_settings_hide_enabled,
                summary = R.string.privilege_settings_hide_description,
            ) {
                listener = OnChangedListener {
                    requests.trySend(Request.SaveSettings)
                }
            }

            clickable(R.string.privilege_settings_hide_manage) {
                clicked {
                    requests.trySend(Request.ManageApps)
                }
            }

            category(R.string.privilege_settings_interface_rename_title)

            switch(
                value = renameEnabledRef,
                title = R.string.privilege_settings_hide_enabled,
            ) {
                listener = OnChangedListener {
                    requests.trySend(Request.SaveSettings)
                }
            }

            editableText(
                value = prefixRef,
                adapter = NullableTextAdapter.String,
                title = R.string.privilege_settings_interface_prefix,
            )

            category(R.string.privilege_settings_vpn_detection_title)

            clickable(R.string.privilege_settings_hide_test) {
                clicked {
                    requests.trySend(Request.RunDetection)
                }
            }
        }

        binding.content.addView(screen.root)
    }

    private fun normalizePrefix(prefix: String): String {
        val trimmed = prefix.trim()

        if (trimmed.isEmpty()) {
            return "en"
        }

        val filtered = buildString(trimmed.length) {
            for (ch in trimmed) {
                if (ch.isLetterOrDigit() || ch == '_') {
                    append(ch)
                }
            }
        }

        return if (filtered.isEmpty()) "en" else filtered
    }
}
