#!/usr/bin/env bash
# Packs ForHerNT for a computer with Linux (docs/linux.md): build/ForHerNT-VERSION-linux-arm64.tar.gz, or with the argument x64
# build/ForHerNT-VERSION-linux-x64.tar.gz. The programs are those of the Android app, which need nothing of Android.
# build_kernel.sh (CPU=x64 for that one), build_shell.sh, build_driver.sh and linux/build_desktop.sh come first. There is no Windows in it: each user gets that from Microsoft with setup.sh.
set -euo pipefail
cd "$(dirname "$0")/.."
case ${1:-arm64} in
    arm64) cpu=arm64 programs=build/android images= ;;
    x64) cpu=x64 programs=build/android-x64 images=--x64 ;;
    *) echo "usage: $0 [arm64|x64]" >&2; exit 2 ;;
esac
name=ForHerNT-linux-$cpu
out=build/$name
version=$(sed -nE 's/.*versionName="([^"]*)".*/\1/p' app/AndroidManifest.xml)
archive=build/ForHerNT-$version-linux-$cpu.tar.gz  # the folder in it has the same name in every version, so that a new one goes over it
rm -rf "$out" "$archive"
mkdir -p "$out/windows" "$out/windows32" "$out/licenses"
cp "$programs/pocketnt" "$out/forhernt"
cp "$programs/pntsetup" linux/setup.sh scripts/download_parallel.py LICENSE ADDITIONAL-TERMS.md "$out/"
cp build/linux-$cpu/{forhernt-desktop,pntgpu,pntvk} "$out/"
ln -s forhernt-desktop "$out/pntsound"  # by which name it is the sound of a session
cp site/static/icon-180.png "$out/forhernt.png"
cp build/linux-src/SDL3-*/LICENSE.txt "$out/licenses/SDL.txt"
sed -E 's#\]\((\.\./)?([a-zA-Z-]+\.md)#](https://github.com/rapzxcwxcorparation/ForHerNT/blob/main/docs/\2#g' docs/linux.md > "$out/README.md"
# windows/ goes into System32 and windows32/ into SysWOW64. In a Windows for x64 the drivers for x64 have the plain names.
drivers="d3d audio sxs ui gl vk"
if [ $cpu = x64 ]; then
    cp build/guest/pntshell64.exe "$out/windows/pntshell.exe"
    for d in $drivers; do cp build/guest/pnt${d}64.dll "$out/windows/pnt$d.dll"; done
else
    cp build/guest/pntshell.exe "$out/windows/"
    for d in $drivers; do cp build/guest/pnt${d}{,64}.dll "$out/windows/"; done
fi
for d in $drivers; do cp build/guest/pnt${d}32.dll "$out/windows32/pnt$d.dll"; done
cp "$out/windows/pntshell.exe" "$out/windows32/"  # as which 32-bit programs find it; the other one runs (spawn.cpp)
python3 scripts/get_windows.py $images --list > "$out/windows-images.txt"
cat "$out"/windows/* "$out"/windows32/* | openssl dgst -sha256 -r | cut -c1-64 > "$out/version"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
ndk="${ANDROID_NDK_HOME:-$(ls -d "$sdk"/ndk/* | sort -V | tail -1)}"
"$(ls "$ndk"/toolchains/llvm/prebuilt/*/bin/llvm-strip | head -1)" --strip-debug "$out/forhernt" "$out/pntsetup"
chmod 755 "$out/forhernt" "$out/pntsetup" "$out"/{forhernt-desktop,pntgpu,pntvk} "$out/setup.sh" "$out/download_parallel.py"
plain=()
tar --version | grep -q bsdtar && plain=(--no-xattrs --no-mac-metadata)  # macOS: what other systems would complain about
tar ${plain[@]+"${plain[@]}"} -czf "$archive" -C build "$name"
echo "[linux] $archive"
