package com.linuxsandbox.app.sandbox

import android.content.Context
import android.os.Environment
import java.io.File

/** 所有路径集中管理。软件包/rootfs 放在 App 私有目录，工作输出放在 /storage/emulated/0/LinuxSandbox */
class SandboxPaths(context: Context) {
    val base = File(context.filesDir, "linux-sandbox")
    val rootfs = File(base, "rootfs")
    val marker = File(base, "rootfs_initialized")
    val tmp = File(base, "tmp")
    val shm = File(base, "shm")
    val fakeProc = File(base, "fake-proc")
    val privateWorkspace = File(base, "workspace")
    /** 下载放在 filesDir 而不是 cacheDir：系统清缓存不会破坏断点续传 */
    val downloadDir = File(base, "download")
    val downloadFile = File(downloadDir, "rootfs.tar.xz")
    val installState = File(base, "install-state.json")
    val rootfsPartial = File(base, "rootfs.partial")

    val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
    val proot = File(nativeLibDir, "libproot.so")
    val loader = File(nativeLibDir, "libproot-loader.so")
    val loader32 = File(nativeLibDir, "libproot-loader32.so")

    /** 共享存储里的输出目录 */
    @Suppress("DEPRECATION")
    val externalOutput = File(Environment.getExternalStorageDirectory(), OUTPUT_DIR_NAME)

    fun isInitialized(): Boolean =
        marker.exists() && File(rootfs, "usr/bin/bash").exists()

    fun prepareRuntimeDirs() {
        listOf(base, tmp, shm, fakeProc, privateWorkspace).forEach { it.mkdirs() }
        tmp.setWritable(true, false)
    }

    /** 能写外部存储就把 /workspace 指向 /storage/emulated/0/LinuxSandbox，否则退回私有目录 */
    fun resolveWorkspace(): File {
        return try {
            externalOutput.mkdirs()
            val probe = File(externalOutput, ".probe")
            probe.writeText("ok")
            probe.delete()
            externalOutput
        } catch (_: Exception) {
            privateWorkspace
        }
    }

    companion object {
        const val OUTPUT_DIR_NAME = "LinuxSandbox"
    }
}
