# LinuxSandbox

独立 Android App（不依赖 Termux）：Kotlin + Jetpack Compose + Gradle Kotlin DSL + CMake/JNI。

- JNI `forkpty` 原生 PTY 终端（ANSI/VT100、UTF-8、动态 Resize，会话可启动/停止/重启）
- 内置 `libproot.so`，以 root 身份启动 Debian 13 Trixie arm64 RootFS 中的 `/bin/bash`
- 首次启动自动下载并初始化 RootFS（存储空间预检、下载进度、断点续传、镜像切换、SHA256 校验、失败重试）
- RootFS：`filesDir/linux-sandbox/rootfs`；工作区映射到 `/workspace`（优先 `/storage/emulated/0/LinuxSandbox`，无权限时退回私有目录）
- 初始化后写入 `nameserver 8.8.8.8 / 8.8.4.4`
- 首次打开终端自动按顺序执行：`apt update` + 基础工具（含 debootstrap）→ 安装 Node.js 22 + npm → `npm install -g @aliyun-meoo/cli` → `meoo --version` → `meoo login`（授权页自动在手机浏览器打开）。全部成功后不再执行，可用 `linux-sandbox-setup` 手动重跑
- 终端打开后停在 `/root`（普通 shell），不会自动进入 `/workspace`

## 构建 APK

推送后 GitHub Actions（`.github/workflows/build-apk.yml`）会自动构建，在 Actions 运行页的 Artifacts 中下载 `LinuxSandbox-apk`。

本地构建：
```bash
bash scripts/fetch-proot.sh      # 下载 PRoot 及依赖到 app/src/main/jniLibs
gradle assembleDebug             # Gradle 8.10.2, JDK 17, NDK 27.2, CMake 3.22.1
```

注意：systemd/systemctl、docker、kvm 等依赖真实内核能力的功能在 PRoot 中通常无法运行；其他软件可用 `apt update && apt install ...` 安装。
