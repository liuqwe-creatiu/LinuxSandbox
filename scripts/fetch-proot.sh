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
# 依赖库使用 App 专属文件名：部分手机系统自带同名但版本较旧的 libtalloc.so，
# 动态链接器会优先加载系统那份，导致 "cannot locate symbol talloc_enable_leak_report"。
cp "$(readlink -f "$T/lib/libtalloc.so.2")" "$OUT/liblstalloc.so"
cp "$S/lib/libandroid-shmem.so" "$OUT/liblsshmem.so"
rm -f "$OUT/libtalloc.so" "$OUT/libandroid-shmem.so"

patchelf --set-soname liblstalloc.so "$OUT/liblstalloc.so"
patchelf --set-soname liblsshmem.so "$OUT/liblsshmem.so"
for lib in libtalloc.so.2 libtalloc.so; do
  patchelf --replace-needed "$lib" liblstalloc.so "$OUT/libproot.so" 2>/dev/null || true
done
patchelf --replace-needed libandroid-shmem.so liblsshmem.so "$OUT/libproot.so"
# 从 libproot.so 所在目录（nativeLibraryDir）查找依赖
patchelf --remove-rpath "$OUT/libproot.so"
patchelf --force-rpath --set-rpath '$ORIGIN' "$OUT/libproot.so" 2>/dev/null || patchelf --set-rpath '$ORIGIN' "$OUT/libproot.so"
patchelf --remove-rpath "$OUT/liblstalloc.so"
patchelf --remove-rpath "$OUT/liblsshmem.so"

# 校验：libproot.so 只依赖 App 自带库和系统 libc/libdl/libm/liblog
NEEDED=$(readelf -d "$OUT/libproot.so" 2>/dev/null | sed -n 's/.*NEEDED.*\[\(.*\)\]/\1/p' || true)
echo "libproot.so NEEDED: $NEEDED"
for n in $NEEDED; do
  case "$n" in
    liblstalloc.so|liblsshmem.so|libc.so|libdl.so|libm.so|liblog.so) ;;
    *) echo "意外的依赖 $n" >&2; exit 1 ;;
  esac
done
chmod 755 "$OUT"/*.so

echo "==> 完成："
ls -l "$OUT"
