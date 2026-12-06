package com.github.kr328.clash.scanner

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

/**
 * Ported from sing-box for Android (PerAppProxyScanner): detects Chinese
 * applications by package name, manifest component names and dex class
 * names matching Chinese vendor/SDK/packer prefixes.
 */
object ChinaAppScanner {
    private const val TAG = "ChinaAppScanner"

    private val skipPrefixList =
        listOf(
            "com.google",
            "com.android.chrome",
            "com.android.vending",
            "com.microsoft",
            "com.apple",
            "com.zhiliaoapp.musically", // Banned by China
            "com.android.providers.downloads",
        )

    private val chinaAppPrefixList =
        listOf(
            "com.tencent",
            "com.alibaba",
            "com.umeng",
            "com.qihoo",
            "com.ali",
            "com.alipay",
            "com.amap",
            "com.sina",
            "com.weibo",
            "com.vivo",
            "com.xiaomi",
            "com.huawei",
            "com.taobao",
            "com.secneo",
            "s.h.e.l.l",
            "com.stub",
            "com.kiwisec",
            "com.secshell",
            "com.wrapper",
            "cn.securitystack",
            "com.mogosec",
            "com.secoen",
            "com.netease",
            "com.mx",
            "com.qq.e",
            "com.baidu",
            "com.bytedance",
            "com.bugly",
            "com.miui",
            "com.oppo",
            "com.coloros",
            "com.iqoo",
            "com.meizu",
            "com.gionee",
            "cn.nubia",
            "com.oplus",
            "andes.oplus",
            "com.unionpay",
            "cn.wps",
        )

    private val chinaAppRegex by lazy {
        ("(" + chinaAppPrefixList.joinToString("|").replace(".", "\\.") + ").*").toRegex()
    }

    // Dex type descriptors of the same prefixes, e.g. com.tencent -> Lcom/tencent.
    private val chinaDescriptorPrefixList by lazy {
        chinaAppPrefixList.map { ("L" + it.replace('.', '/')).toByteArray(Charsets.US_ASCII) }
    }

    // Fast path: walk the dex string pool and match its entries against the
    // descriptor prefixes. All type descriptors live in the string pool, so
    // this finds every class/field/method reference to Chinese types while
    // only touching the small string table instead of the whole dex image.
    private fun dexStringPoolMatches(bytes: ByteArray): Boolean? {
        if (bytes.size < 0x40) return null
        if (bytes[0] != 'd'.code.toByte() || bytes[1] != 'e'.code.toByte() ||
            bytes[2] != 'x'.code.toByte() || bytes[3] != '\n'.code.toByte()
        ) {
            return null
        }

        val stringIdsSize = readU32(bytes, 0x38)
        val stringIdsOff = readU32(bytes, 0x3C)
        if (stringIdsSize <= 0 || stringIdsOff <= 0 ||
            stringIdsOff < 0 || stringIdsOff + stringIdsSize * 4 > bytes.size
        ) {
            return null
        }

        for (i in 0 until stringIdsSize) {
            var p = readU32(bytes, stringIdsOff + i * 4)
            if (p <= 0 || p >= bytes.size) continue

            // uleb128 utf16 length, then mutf-8 bytes, then NUL
            while (p < bytes.size && (bytes[p].toInt() and 0x80) != 0) p++
            p++

            val start = p
            while (p < bytes.size && bytes[p] != 0.toByte()) p++

            val length = p - start
            for (prefix in chinaDescriptorPrefixList) {
                if (length >= prefix.size && bytes.regionMatches(start, prefix)) {
                    return true
                }
            }
        }

        return false
    }

    private fun ByteArray.regionMatches(offset: Int, needle: ByteArray): Boolean {
        for (j in needle.indices) {
            if (this[offset + j] != needle[j]) {
                return false
            }
        }
        return true
    }

    private fun readU32(bytes: ByteArray, off: Int): Int {
        return (bytes[off].toInt() and 0xff) or
            ((bytes[off + 1].toInt() and 0xff) shl 8) or
            ((bytes[off + 2].toInt() and 0xff) shl 16) or
            ((bytes[off + 3].toInt() and 0xff) shl 24)
    }

    private fun ByteArray.indexOf(needle: ByteArray): Int {
        outer@ for (i in 0..size - needle.size) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) {
                    continue@outer
                }
            }
            return i
        }
        return -1
    }

    suspend fun scanAllChinaApps(
        context: Context,
        includeSystem: Boolean = true,
    ): Set<String> = withContext(Dispatchers.Default) {
        val packageManagerFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PackageManager.MATCH_UNINSTALLED_PACKAGES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_UNINSTALLED_PACKAGES
        }
        val installedPackages = context.packageManager.getInstalledPackages(packageManagerFlags)
        val chinaApps = mutableSetOf<String>()
        installedPackages.map { packageInfo ->
            async {
                if (!includeSystem && isSystemApp(packageInfo)) {
                    return@async
                }
                if (scanChinaPackage(context, packageInfo)) {
                    synchronized(chinaApps) {
                        chinaApps.add(packageInfo.packageName)
                    }
                }
            }
        }.awaitAll()
        chinaApps.toSet()
    }

    fun isSystemApp(packageInfo: PackageInfo): Boolean {
        val flags = packageInfo.applicationInfo?.flags ?: return false
        return flags and ApplicationInfo.FLAG_SYSTEM != 0 ||
            flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
    }

    fun scanChinaPackage(context: Context, packageInfo: PackageInfo): Boolean {
        val packageName = packageInfo.packageName
        if (packageName == context.packageName) return false
        skipPrefixList.forEach {
            if (packageName == it || packageName.startsWith("$it.")) return false
        }

        if (packageName.matches(chinaAppRegex)) {
            Log.d(TAG, "Match package name: $packageName")
            return true
        }
        try {
            val appInfo = packageInfo.applicationInfo ?: return false
            val componentFlags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
            val archivePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                !appInfo.splitPublicSourceDirs.isNullOrEmpty()
            ) {
                File(appInfo.publicSourceDir).parent
            } else {
                appInfo.publicSourceDir
            }
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    archivePath,
                    PackageManager.PackageInfoFlags.of(componentFlags.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(archivePath, componentFlags)
            }
            archiveInfo?.services?.forEach {
                if (it.name.matches(chinaAppRegex)) {
                    Log.d(TAG, "Match service ${it.name} in $packageName")
                    return true
                }
            }
            archiveInfo?.activities?.forEach {
                if (it.name.matches(chinaAppRegex)) {
                    Log.d(TAG, "Match activity ${it.name} in $packageName")
                    return true
                }
            }
            archiveInfo?.receivers?.forEach {
                if (it.name.matches(chinaAppRegex)) {
                    Log.d(TAG, "Match receiver ${it.name} in $packageName")
                    return true
                }
            }
            archiveInfo?.providers?.forEach {
                if (it.name.matches(chinaAppRegex)) {
                    Log.d(TAG, "Match provider ${it.name} in $packageName")
                    return true
                }
            }
            ZipFile(File(appInfo.publicSourceDir)).use {
                for (packageEntry in it.entries()) {
                    if (packageEntry.name.startsWith("firebase-")) return false
                }
                for (packageEntry in it.entries()) {
                    if (!(
                            packageEntry.name.startsWith("classes") &&
                                packageEntry.name.endsWith(".dex")
                            )
                    ) {
                        continue
                    }
                    if (packageEntry.size > 15000000) {
                        Log.d(TAG, "Confirm $packageName due to large dex file")
                        return true
                    }
                    val bytes = it.getInputStream(packageEntry).readBytes()
                    when (dexStringPoolMatches(bytes)) {
                        true -> {
                            Log.d(TAG, "Match dex string pool in $packageName")
                            return true
                        }
                        false -> Unit
                        null -> {
                            // Not a standard dex image, fall back to a raw scan.
                            for (descriptor in chinaDescriptorPrefixList) {
                                if (bytes.indexOf(descriptor) >= 0) {
                                    Log.d(TAG, "Match dex descriptor in $packageName")
                                    return true
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error scanning package $packageName", e)
        }
        return false
    }
}
