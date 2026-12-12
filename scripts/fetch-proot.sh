#!/usr/bin/env bash
# 下载 arm64 Android 版 PRoot 及其依赖，改名为 lib*.so 放入 jniLibs，
# 使其随 APK 安装到 nativeLibraryDir（Android 10+ 只有这里允许执行二进制）。
# 仅在构建时使用 Termux 软件仓库里编译好的二进制，运行时不依赖 Termux App。
# 依赖：curl、ar(binutils)、tar、xz、patchelf
set -euo pipefail

REPO="${TERMUX_REPO:-https://packages.termux.dev/apt/termux-main}"
ARCH=aarch64
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/app/src/main/jniLibs/arm64-v8a"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

for tool in curl ar tar patchelf; do
  command -v "$tool" >/dev/null || { echo "缺少 $tool，请先安装" >&2; exit 1; }
done

echo "==> 获取软件包索引"
curl -fsSL "$REPO/dists/stable/main/binary-$ARCH/Packages" -o "$WORK/Packages"

fetch() {
  local pkg="$1" file
  file=$(awk -v p="$pkg" '$1=="Package:"{c=$2} $1=="Filename:" && c==p {print $2; exit}' "$WORK/Packages")
  [ -n "$file" ] || { echo "找不到 $pkg" >&2; exit 1; }
  echo "==> 下载 $file"
  curl -fsSL "$REPO/$file" -o "$WORK/$pkg.deb"
  mkdir -p "$WORK/$pkg"
  (cd "$WORK/$pkg" && ar x "../$pkg.deb" && tar xf data.tar.*)
}

fetch proot
fetch libtalloc
fetch libandroid-shmem

P="$WORK/proot/data/data/com.termux/files/usr"
T="$WORK/libtalloc/data/data/com.termux/files/usr"
S="$WORK/libandroid-shmem/data/data/com.termux/files/usr"

mkdir -p "$OUT"
cp "$P/bin/proot"              "$OUT/libproot.so"
cp "$P/libexec/proot/loader"   "$OUT/libproot-loader.so"
[ -f "$P/libexec/proot/loader32" ] && cp "$P/libexec/proot/loader32" "$OUT/libproot-loader32.so"
cp "$(readlink -f "$T/lib/libtalloc.so.2")" "$OUT/libtalloc.so"
cp "$S/lib/libandroid-shmem.so" "$OUT/libandroid-shmem.so"

# 去掉 Termux 的 RUNPATH，依赖改成 jniLibs 里能打包的名字
patchelf --replace-needed libtalloc.so.2 libtalloc.so "$OUT/libproot.so"
patchelf --remove-rpath "$OUT/libproot.so"
patchelf --set-soname libtalloc.so "$OUT/libtalloc.so"
patchelf --remove-rpath "$OUT/libtalloc.so"
patchelf --remove-rpath "$OUT/libandroid-shmem.so"
chmod 755 "$OUT"/*.so

echo "==> 完成："
ls -l "$OUT"
