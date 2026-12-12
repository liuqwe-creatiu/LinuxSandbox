package com.linuxsandbox.app.sandbox

import android.content.Context
import android.system.Os
import java.io.File

/**
 * 把 assets/guest 里的脚本写进 RootFS。每次启动终端都会调用，
 * 所以已经初始化过的旧环境升级 App 后也能拿到新的首次配置流程。
 */
object GuestScripts {
    private val files = listOf(
        Triple("guest/00-linux-sandbox.sh", "etc/profile.d/00-linux-sandbox.sh", 0b110_100_100),
        Triple("guest/zz-first-boot.sh", "etc/profile.d/zz-first-boot.sh", 0b110_100_100),
        Triple("guest/linux-sandbox-setup", "usr/local/bin/linux-sandbox-setup", 0b111_101_101),
        Triple("guest/xdg-open", "usr/local/bin/xdg-open", 0b111_101_101),
    )

    fun install(context: Context, rootfs: File) {
        for ((asset, target, mode) in files) {
            val content = context.assets.open(asset).use { it.readBytes() }
            val f = File(rootfs, target)
            f.parentFile?.mkdirs()
            if (f.exists() && !isSymlink(f) && f.readBytes().contentEquals(content)) continue
            try { Os.remove(f.absolutePath) } catch (_: Exception) { }
            f.writeBytes(content)
            try { Os.chmod(f.absolutePath, mode) } catch (_: Exception) { }
        }
    }

    private fun isSymlink(f: File): Boolean = try {
        android.system.OsConstants.S_ISLNK(Os.lstat(f.absolutePath).st_mode)
    } catch (_: Exception) { false }
}
