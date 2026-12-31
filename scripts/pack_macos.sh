#!/usr/bin/env bash
# Packs ForHerNT for a Mac with an Apple chip (docs/macos.md): the app, build/ForHerNT.app, which has the command inside, and the
# same as an archive, build/ForHerNT-VERSION-macos-arm64.zip. The programs that run in
# its virtual machine are those of the Android app. Before it: build_kernel.sh, build_shell.sh and build_driver.sh, then
# build_linux.sh, build_guest.sh and build_host.sh in macos/. There is no Windows in it: each user gets that with setup.sh.
set -euo pipefail
cd "$(dirname "$0")/.."
name=ForHerNT-macos-arm64
out=$PWD/build/$name
version=$(sed -nE 's/.*versionName="([^"]*)".*/\1/p' app/AndroidManifest.xml)
archive=$PWD/build/ForHerNT-$version-macos-arm64.zip
rm -rf "$out" "$archive"
mkdir -p "$out/windows" "$out/windows32" "$out/lib" "$out/licenses"

cp build/macos/forhernt linux/setup.sh scripts/download_parallel.py LICENSE ADDITIONAL-TERMS.md "$out/"
sed -E 's#\]\((\.\./)?([a-zA-Z-]+\.md)#](https://github.com/rapzxcwxcorparation/ForHerNT/blob/main/docs/\2#g' docs/macos.md > "$out/README.md"
cp build/guest/pntshell.exe build/guest/pnt{d3d,audio,sxs,ui,gl}{,64}.dll "$out/windows/"
for d in d3d audio sxs ui gl; do cp build/guest/pnt${d}32.dll "$out/windows32/pnt$d.dll"; done  # for SysWOW64
cp build/guest/pntshell.exe "$out/windows32/"  # as which 32-bit programs find it; the other one runs (spawn.cpp)
python3 scripts/get_windows.py --list > "$out/windows-images.txt"
cp build/macos/{libkrun.dylib,gvproxy,pntgpu,libMoltenVK.dylib,linux,linux.files,empty.img.gz} "$out/lib/"
cp build/macos/{libkrun,gvproxy,moltenvk}.txt "$out/licenses/"
cp macos/COPYING.linux "$out/licenses/linux.txt"
cp build/macos/linux.config "$out/licenses/linux.config"

chmod 755 "$out/forhernt" "$out/setup.sh" "$out/download_parallel.py" "$out"/lib/{gvproxy,pntgpu,libkrun.dylib,libMoltenVK.dylib}
# With SIGN_AS, the name of a "Developer ID Application" certificate, it is as Apple's notary wants it (notarize_macos.sh).
sign() {
    local how=(-f -s "${SIGN_AS:--}")
    [ -z "${SIGN_AS:-}" ] || how+=(--timestamp --options runtime)
    local said
    said=$(codesign "${how[@]}" "$@" 2>&1) || { echo "$said" >&2; return 1; }
}
for f in libkrun.dylib gvproxy libMoltenVK.dylib pntgpu; do sign -i "com.forhernt.${f%.dylib}" "$out/lib/$f"; done
sign -i com.forhernt.command --entitlements macos/forhernt.entitlements "$out/forhernt"
# Who has a Windows with the drivers of another version gets these (macos/app/setup.m).
cat "$out"/windows/* "$out"/windows32/* | shasum -a 256 | cut -c1-64 > "$out/version"

app=$PWD/build/ForHerNT.app
rm -rf "$app"
cp -R build/macos/ForHerNT.app "$app"
cp -R "$out" "$app/Contents/Resources/forhernt"
sign --entitlements macos/app/ForHerNT.entitlements "$app"
codesign --verify --strict "$app"
ditto -c -k --keepParent "$app" "$archive"
echo "[macos] $app, $archive"
