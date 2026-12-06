package com.github.kr328.clash.privilege.client

import android.content.Context
import android.os.RemoteException
import android.util.Log
import com.github.kr328.clash.BuildConfig
import com.github.kr328.clash.privilege.DebugInfoExporter
import com.github.kr328.clash.privilege.HookModuleVersion
import com.github.kr328.clash.privilege.HookStatusKeys
import com.github.kr328.clash.design.store.PrivilegeStore
import com.github.kr328.clash.privilege.ipc.PackageEntry
import com.github.kr328.clash.privilege.ipc.ParceledListSlice

object PrivilegeSettingsClient {
    private const val TAG = "PrivilegeSettingsClient"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var store: PrivilegeStore? = null

    data class ExportResult(val outputPath: String?, val error: String?)

    fun register(context: Context) {
        appContext = context.applicationContext
        store = PrivilegeStore(context.applicationContext).also { s ->
            if (s.enabled && context.packageName !in s.packages) {
                s.packages = s.packages + context.packageName
            }
        }
        sync()
    }

    fun sync(): Throwable? {
        val context = appContext ?: return null
        val store = store ?: return null
        if (isVersionMismatch()) return null
        val binder = ConnectivityBinderUtils.getBinder(context) ?: return null
        return ConnectivityBinderUtils.withParcel { data, reply ->
            data.writeInterfaceToken(HookStatusKeys.DESCRIPTOR)
            data.writeInt(if (store.enabled) 1 else 0)
            ParceledListSlice(store.packages.map { PackageEntry(it) }).writeToParcel(data, 0)
            data.writeInt(if (store.interfaceRenameEnabled) 1 else 0)
            data.writeString(store.interfacePrefix)
            try {
                val ok = binder.transact(HookStatusKeys.TRANSACTION_UPDATE_PRIVILEGE_SETTINGS, data, reply, 0)
                reply.readException()
                if (!ok) {
                    val error = RemoteException()
                    Log.w(TAG, "Privilege settings sync failed: transaction not handled", error)
                    return@withParcel error
                }
                return@withParcel null
            } catch (e: RemoteException) {
                Log.w(TAG, "Privilege settings sync failed: remote exception", e)
                return@withParcel e
            } catch (e: RuntimeException) {
                Log.w(TAG, "Privilege settings sync failed: bad reply", e)
                return@withParcel e
            }
        }
    }

    suspend fun exportDebugInfo(outputPath: String): ExportResult {
        val context = appContext
            ?: return ExportResult(null, "context unavailable")
        return try {
            val path = DebugInfoExporter.export(context, outputPath, BuildConfig.APPLICATION_ID)
            ExportResult(path, null)
        } catch (e: Throwable) {
            Log.e(TAG, "Export debug info failed", e)
            ExportResult(null, e.message ?: "export failed")
        }
    }

    private fun isVersionMismatch(): Boolean {
        val status = HookStatusClient.status.value ?: return false
        return status.version != HookModuleVersion.CURRENT
    }
}
