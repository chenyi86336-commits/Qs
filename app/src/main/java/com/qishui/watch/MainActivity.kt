package com.qishui.watch

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.qishui.watch.ui.Phase1Md3Screen
import com.qishui.watch.ui.theme.QishuiWatchTheme
import java.security.MessageDigest

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dataDir = filesDir.absolutePath
        val signShort = readSigningSha256Prefix(this)
        setContent {
            QishuiWatchTheme {
                Phase1Md3Screen(
                    dataDir = dataDir,
                    signShort = signShort,
                )
            }
        }
    }
}

private fun readSigningSha256Prefix(context: Context): String {
    return runCatching {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        val signingInfo = pkgInfo.signingInfo
        val certBytes = signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            ?: signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
            ?: return@runCatching "未知"
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        digest.joinToString(separator = "") { b -> "%02X".format(b) }.take(12)
    }.getOrDefault("读取失败")
}
