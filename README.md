<div align="center">
  <img src="docs/images/banner.svg" alt="NativeNT banner" width="100%">

  <h3>Run genuine Windows 11 on Android, Linux and Mac.</h3>

  <p>Unmodified Windows 11 and Windows programs on ARM64 Android, Linux ARM64/x64,<br>
  and Apple-silicon Macs. One user-mode NT kernel, three platforms.</p>

  <p>
    <a href="https://github.com/rapzxcwxcorparation/NativeNT/releases/latest/download/NativeNT.apk">
      <img src="https://img.shields.io/badge/Download-NativeNT.apk-111111?style=for-the-badge&logo=android&logoColor=white" alt="Download NativeNT.apk">
    </a>
    <a href="https://github.com/rapzxcwxcorparation/NativeNT/releases">
      <img src="https://img.shields.io/badge/Releases-v0.5.10-333333?style=for-the-badge&logo=github&logoColor=white" alt="Releases">
    </a>
    <a href="docs/linux.md">
      <img src="https://img.shields.io/badge/Desktop-Linux%20%26%20macOS-333333?style=for-the-badge&logo=linux&logoColor=white" alt="Desktop guide">
    </a>
    <a href="docs/use.md">
      <img src="https://img.shields.io/badge/Docs-User%20guide-333333?style=for-the-badge&logo=readthedocs&logoColor=white" alt="User guide">
    </a>
  </p>

  <p>
    <img src="https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square" alt="License GPL-3.0">
    <img src="https://img.shields.io/badge/platform-Android%20ARM64-3ddc84?style=flat-square" alt="Platform Android ARM64">
    <img src="https://img.shields.io/badge/platform-Linux%20%7C%20macOS-333333?style=flat-square" alt="Platform Linux and macOS beta">
    <img src="https://img.shields.io/badge/Android-10%2B-3ddc84?style=flat-square" alt="Android 10+">
    <img src="https://img.shields.io/badge/version-0.5.10-111111?style=flat-square" alt="Version 0.5.10">
  </p>
</div>

## Overview

NativeNT runs unmodified Windows 11 and Windows programs with a user-mode NT kernel. On Android and Linux the kernel and
programs are ordinary processes of the system; on an Apple-silicon Mac they run in a tiny Linux virtual machine that
NativeNT brings along. Microsoft's own DLLs do the Windows work while NativeNT answers their system calls.

- **Real Windows, not an emulator.** Code runs on the processor: ARM64 natively, x64 and 32-bit natively on x64
  Linux, and everything else through Windows 11 for Arm's Prism translation layer.
- **No Windows VM and no root.** Android and Linux need no virtual machine at all. The Mac app bundles a tiny Linux VM
  for the kernel layer; no Windows VM and no root anywhere.
- **Stock or Tiny11 on Android.** Pick Microsoft's official Windows 11 Pro for Arm image or NTDEV's lightweight
  Tiny11 25H2 Arm64.
- **Desktop builds.** A Linux window app and command for ARM64/x64, and `NativeNT.app` plus command for Apple-silicon
  Macs, sharing one Windows installation per computer.
- **Built for touch.** On-screen keyboard, virtual mouse, gestures, display scaling and persistent input switches.
- **Background and lock-screen ready.** Setup and Windows keep running when you leave the app, turn the screen off or
  lock the phone; the desktop is shown over the lock screen when the screen wakes.
- **One identity.** Monochrome launcher icon, loading screen, notification icon, shell accent and branded wallpaper.

NativeNT is an independent fork of [PocketNT](https://github.com/everettjf/PocketNT) with its own name, package
(`com.forhernt.app`), icons, visual identity and setup experience. It is not PocketNT and is not endorsed by or
affiliated with the upstream project.

## Quick start on Android

| Step | Action |
| :---: | --- |
| **1** | [Download `NativeNT.apk`](https://github.com/rapzxcwxcorparation/NativeNT/releases/latest/download/NativeNT.apk) and open it on the phone. Allow installation from the browser or file manager if Android asks. |
| **2** | Choose **Windows 11** (official Microsoft image) or **Tiny11** (English-only community image). |
| **3** | **Can this phone run Windows?** checks Android version, ARM64, 4 KB pages, memory, free storage and GPU before anything is downloaded. Then accept the license and tap **Download and install** — or tap **I have the ISO file** to use a `.iso` already in `Download/NativeNT`; the picker opens there and selects it. |
| **4** | Wait for download, verification and installation. You can switch apps, lock the phone or swipe NativeNT away; setup continues and opens the desktop automatically when it finishes. |

> **First desktop start:** Windows creates its user profile on first launch, so the first boot takes a little longer.

## Quick start on Linux and Mac (beta)

| Platform | Download and run | Needs |
| --- | --- | --- |
| **Linux ARM64** | `NativeNT-0.5.3-linux-arm64.tar.gz` → unpack → `./nativent-desktop` | ARM64 Linux, 4 KB memory pages, glibc 2.35+, X11 or Wayland |
| **Linux x64** | `NativeNT-0.5.3-linux-x64.tar.gz` → unpack → `./nativent-desktop` | x64 Linux, 4 KB pages, glibc 2.35+, X11 or Wayland |
| **macOS** | `NativeNT-0.5.3-macos-arm64.zip` → unpack → move `NativeNT.app` to Applications → open | Apple-silicon Mac, macOS 14 or newer |

All three archives are on the [releases page](https://github.com/rapzxcwxcorparation/NativeNT/releases). The first
launch asks for the Windows language and Microsoft's terms, then downloads and installs Microsoft's official Windows 11
Pro for Arm image. Tiny11 is currently selectable in the Android app only.

- **Linux:** `./nativent-desktop --menu` adds NativeNT to the application menu; `./nativent cmd.exe /c ver` runs
  console programs from a terminal. Full guide: [Linux](docs/linux.md).
- **macOS:** the app and the bundled `nativent` command share
  `~/Library/Application Support/NativeNT/windows.img`. Full guide: [macOS](docs/macos.md).
- **Space:** about 14 GB free on Linux, 16 GB on macOS, while Windows is installed.

## Choose your Windows image

| | **Windows 11** | **Tiny11** |
| --- | --- | --- |
| **Source** | Microsoft | NTDEV, community build |
| **Version** | Windows 11 Pro 26H2 for Arm | Windows 11 Pro 25H2 for Arm (build 26200) |
| **Languages** | 19 | English only |
| **Download size** | 6.3 to 6.7 GB | 5.6 GB (`5,554,755,584` bytes) |
| **Source server** | Microsoft delivery servers | archive.org (`tiny11_25H2_Oct25_arm64.iso`) |
| **Integrity** | SHA-256 | SHA-1 + MD5 published by archive.org |
| **Image file** | `.esd` | `.iso` (UDF, UEFI-bootable installer) |
| **32-bit (x86) add-on** | Yes, from the app after install | Yes, from the Tiny11 ISO after install |
| **Office LTSC 2021** | Yes, with the 32-bit add-on | Yes, with the 32-bit add-on |
| **Included apps** | Full Windows | No Edge, no OneDrive setup, fewer built-in apps |

In the Android app, both options install into `storage/Download/NativeNT/`. NativeNT verifies the exact size and
checksum before installing anything. Other images are rejected by the stock app; the native `pntsetup` tool can unpack
other ARM64 Windows 11 Pro images from a shell. The Linux and macOS betas currently use Microsoft's official image only.

> Tiny11 is a community project by NTDEV and is not affiliated with or endorsed by Microsoft or NativeNT. A valid
> Windows 11 license is required in both cases. All official links and hashes are listed in
> [The Windows image](docs/windows-image.md).

## Requirements

| | **Android** | **Linux (beta)** | **macOS (beta)** |
| --- | --- | --- | --- |
| **Hardware** | ARM64 phone or tablet | ARM64 or x64 computer | Apple-silicon Mac |
| **System** | Android 10 (API 29)+, 64-bit | 4 KB memory pages; glibc 2.35+ and X11/Wayland for the desktop | macOS 14 or newer |
| **Storage** | About 11 GB free for Windows (Lite install), 22 GB or more with Office | About 14 GB free while installing | About 16 GB free while installing |
| **Graphics** | Phone GPU via Vulkan, else CPU | Optional Vulkan driver, else CPU | Metal via MoltenVK; CPU for D3D9/12 |
| **License** | Windows 11 license | Windows 11 license | Windows 11 license |
| **Root / computer** | No root, no computer | No root | No root, no extra setup |

On Android, the app checks the phone before downloading: Android 10 or newer, ARM64, 4 KB memory pages, at least 3 GB
of RAM (6 GB or more is better for browsing and Office), about 11 GB free (22 GB or more with Office) and a Vulkan GPU
it knows (otherwise Windows draws on the processor, slower). 16 KB-page devices are rejected. On x64 Linux, 32-bit
Windows programs need Linux 5.9+ and `fsgsbase`. On both Android and Linux, graphics draw through the GPU when its
Vulkan driver supports what the Direct3D layer needs, and on the processor otherwise.

## Features

**Windows runtime**

- Native ARM64 Windows 11 without a virtual machine.
- x64 programs through Windows 11 for Arm's Prism translation layer.
- 32-bit (x86) programs when the 32-bit part is present (official image or Tiny11; `add x86` via `pntsetup`).
- Direct3D 11 and OpenGL 3.3 through Vulkan; Direct3D 9 and 12 on the processor.
- Sound playback and recording through Android's audio system, with a **Volume** tile (0–200 %, default 100 % already boosted)
  and a soft limiter so Windows programs sound louder without cracking.
- **Phone camera in Windows programs:** the phone's front and back cameras appear to Windows as a virtual camera ("NativeNT Camera")
  at 720p, readable by Camera, browsers, Zoom, Teams and other Media Foundation programs. **System → Phone camera** chooses the
  side and can keep the back camera's flashlight lit while a program uses the camera. It asks Android for camera permission
  the first time a program opens it; the picture is upright for any sensor orientation and mirrored like a webcam, and
  `C:\ProgramData\NativeNT\camera.log` records registration and frame-server requests.
- **Updates keep your Windows:** installed programs in Program Files, Program Files (x86), ProgramData and user data survive app
  updates and reinstalling Windows, and NativeNT's own files plus the desktop's Office and speed-up `.bat` files are restored if missing.
  *Update* downloads the APK inside the app, verifies its SHA-256, and hands it to Android's installer without opening a browser.
- **One-tap Office for college:** **Get programs** lists Microsoft Office LTSC 2021 (Word, Excel, PowerPoint) on the stock
  image and LibreOffice 26.8.4 on both stock and Tiny11 under *For college*. Office checks for 32-bit program support, offers
  to add it, and starts the Office installer inside Windows; LibreOffice installs its native ARM64 MSI with no add-on and no
  activation. Each row shows *installed* once its programs are found.
- **Tiny11 first-start programs before the desktop:** on Tiny11, **Make it yours** has a checklist (LibreOffice, Chrome and
  7-Zip ticked by default; VLC, Notepad++ and Everything optional). The shell runs `firstboot-programs.ps1` before the
  taskbar and desktop appear and waits for it, so every ticked program and its desktop and Start shortcuts are already
  installed when the desktop opens. The Android loading screen shows each download, checksum and install step from
  `ProgramData/NativeNT/programs.status`; the log is in `ProgramData/NativeNT/programs.log`. `programs.done` marks the root
  as handled, with a 60-minute cap so a stuck download never blocks the desktop forever. LibreOffice is the Office
  alternative that needs no 32-bit add-on or activation and opens Word, Excel and PowerPoint files.
- **Desktop wallpaper choice:** 15 choices: the flowing graphite contour wallpaper with the NativeNT heart-prompt mark and
  wordmark (default), 13 more dark monochrome designs, or Windows 11's bright Microsoft wallpaper. Setup shows them as a grid
  of picture thumbnails under a large live preview: tapping a tile previews that wallpaper at once, and the picked tile gets
  an accent frame and bold name. The original `img0.jpg` is kept before the monochrome image takes its place, and setup
  writes the choice to `ProgramData/NativeNT/setup.ini` for the shell and first-start script to apply; the designs live in
  `ProgramData/NativeNT/wallpaper-<id>.jpg`. On roots upgraded from 0.5.8 or earlier, where `img0.jpg` was already replaced,
  another Microsoft wallpaper left in `Windows\Web\Wallpaper` is kept instead; if none is there, the Windows choice falls
  back to monochrome.
- **Shared folder:** `C:\Users\user\Shared` on Windows is Android's **Shared** root in the file manager — the same folder from both sides.
  There is a *Shared* shortcut in the Start menu.
- .NET, PowerShell, Windows Installer packages, desktop software and games — see [Programs that work](docs/programs.md).
- **Office LTSC 2021 on the desktop:** `Install Office.bat` downloads Microsoft's Office Deployment Tool (pinned URL and SHA-256),
  installs Word, Excel and PowerPoint from Office LTSC 2021 Professional Plus and activates them through `ospp.vbs` against KMS hosts.
  Needs the 32-bit add-on (added from the stock image or Tiny11) and about 10 GB free.
**Setup and background**

- **Permission checklist first:** before setup or the Windows desktop opens, Camera, Microphone, Notifications and Phone
  files are listed with boxes that tick only when Android allows them. **Allow all** asks for everything missing, **Next**
  unlocks when all four are allowed, and the checklist returns whenever a permission is revoked.
- Guided setup in 25 app languages; 19 Windows UI languages for the official image.
- **Optimize checkbox and Make it yours page:** the OS choice page has **Optimize Windows brutally**, on by default; **Make
  it yours** chooses the first-start trim parts (bloatware/ads/apps, heavy services/telemetry, visuals), one of 15 wallpapers,
  the theme, and for Tiny11 the programs to install on first start. Setup stays upright in portrait and the desktop turns to
  landscape, with a fully filled loading bar, fading setup pages and a desktop fade-in when animations are enabled.
- **One-time brutal first-start trim:** speed-up on first Windows start (foreground/MMCSS priority, power throttling, Game
  DVR, background apps, Copilot/Recall, telemetry, ads, services, diagnostics/update/maintenance tasks, bloatware removal,
  Defender scan CPU cap, Store auto-updates, TCP latency, temp caches) runs once per root from the shell after the desktop
  opens; `firstboot.ps1` logs to `ProgramData/NativeNT/firstboot.log`, applies the chosen wallpaper and leaves later starts
  alone. Ticked Tiny11 programs are installed earlier, before the desktop first opens, by `firstboot-programs.ps1`.
  `Speed Up Windows.bat` remains on the desktop to run the trim manually.
- **Phone check first:** Android version, ARM64, 4 KB pages, RAM, storage and GPU are checked before anything is downloaded.
- Resumable Windows image download over 8 HTTP range connections, with pause, retry, metered-network warning and notification progress.
- Background setup with a foreground service and wake lock: keeps running when switching apps, locking the screen
  or swiping the task away, then enters the desktop automatically.
- Lock-screen mode: Windows keeps running with the screen off and stays visible over the lock screen.
- Exact size and hash checks: SHA-256 for Microsoft images, SHA-1 + MD5 for Tiny11.
- Lite root by default — File Explorer, Command Prompt, PowerShell, Task Manager, Registry Editor, Control Panel
  and Character Map, without Edge or the 32-bit part.
- Local image picker that opens `Download/NativeNT` and selects the ISO or ESD already there; copied official link and
  `rootfs.tar` import for advanced testing.
- **Tight-memory defaults:** on phones Android marks as low-RAM or with 4 GB or less of RAM, NativeNT starts at 75% render
  resolution and with smooth zoom off unless the user picks otherwise, sets `POCKETNT_LOW_RAM=1` for the kernel, and keeps
  a smaller spare frame pool in the graphics driver.

**Desktop (beta)**

- **Linux ARM64 and x64:** native `nativent` command and `nativent-desktop` window app with clipboard, input methods,
  PipeWire/PulseAudio/ALSA sound, and Direct3D 11, OpenGL 3.3 and optional Vulkan through the system GPU.
- **macOS on Apple silicon:** `NativeNT.app` (`com.forhernt.mac`) and a bundled `nativent` command share one Windows
  disk, with a tiny libkrun Linux VM, Metal-backed graphics and updater built in.
- **NativeNT naming throughout:** `NativeNT.app`, `nativent`, `nativent-desktop`, `~/.local/state/nativent` on Linux,
  and `NativeNT` folders under `~/Library` on macOS. Internal `POCKETNT_*` variables, the Android package `com.forhernt.app`
  and existing data folders migrate to `ProgramData/NativeNT` so installed updates and programs keep working.

**Phone experience**

- **Built-in Windows keyboard:** 84-key 75% layout (function row, arrows, navigation cluster), comes up when you tap a text field
  instead of Android's keyboard. It is compact and translucent, floats over the desktop without reserving screen space, starts at
  82% width near the bottom, stays clear of camera cutouts and corners, and can be dragged anywhere by its slim header. Adjustable
  from 50% to 100% of the screen width with a slider that scales keys and labels, folds to a small draggable pill with the minus
  chip and comes back with a tap, Full or Split for two thumbs, an IME chip that switches to Android's keyboard, and a hide key.
  A menu switch puts Android's keyboard back. **Separate keyboard screen** (in the keyboard menu or **Controls → Keyboard**)
  puts the keyboard in its own pane below Windows; the desktop fits the space above with the chosen screen mode and returns
  to full size when the keyboard closes.
- Virtual mouse mode with a larger easy-touch dock for left, right, drag and the scroll wheel.
- **Keyboard controls** and **Mouse controls** master switches, remembered between sessions and ON by default;
  physical keyboards and mice always work.
- **Game controller menu:** Guide (or Select) opens NativeNT's menu while Windows owns the pad; the D-pad walks groups,
  rows and switches, A picks or flips one, and B goes back or closes the menu.
- Scaling, custom DPI, stretching, rotation, rounded-corner and cutout clearance.
- Programs as Android windows or on the full desktop, with home-screen shortcuts.
- Phone storage as drive D:, USB optical drives as drive E:, and shared clipboard.

## Using NativeNT

On Android, the gestures below drive Windows.

| Action | Gesture |
| --- | --- |
| Left click | Tap |
| Right click | Long press |
| Scroll | One-finger drag |
| Zoom | Two-finger pinch |
| Keyboard | Tap a text field or the keyboard button |
| Menu | Taskbar button or the bar handle |
| Virtual mouse | **Mouse** in the bar |

More guides: [Linux](docs/linux.md) · [macOS](docs/macos.md) · [Android install](docs/install.md) ·
[Android use](docs/use.md) · [USB optical drives](docs/usb-optical.md) · [Programs](docs/programs.md)

## How it works

![NativeNT architecture](docs/images/architecture.svg)

1. **Load:** `ntdll.dll` and the program are mapped as Windows would map them; Microsoft's own loader does the rest.
2. **Translate:** x64 Windows DLLs use a second view for x64 callers, still ARM64 code; only the program's own code
   runs through Prism.
3. **System calls:** each call raises a signal; the kernel serves it using call numbers read from the DLLs at startup.
4. **Processes:** every Windows process is an Android process; registry, window state and shared kernel objects
   live in memory mapped by all of them, and common DLLs are mapped once.
5. **Desktop and graphics:** Microsoft's folder windows and icons are Microsoft code; NativeNT provides Start, the
   taskbar and notifications. Direct3D loads the display driver, which draws with Vulkan.

See [Architecture](docs/architecture.md) for the detailed design. Those documents originate from upstream PocketNT;
read "PocketNT" there as the upstream project.

## Project status

| | |
| --- | --- |
| **Version** | `0.5.17` (versionCode `71`) |
| **Build** | Kernel (with Rust fast paths), shell, drivers, camera daemon, `pntsetup` and the Android APK build cleanly from source. Debug-signed APK: 8.0 MB. |
| **Verified** | Translation/tree check, API-level check, Rust unit tests and host parity tests, mocked `speedup.ps1`/`firstboot.ps1`/`firstboot-programs.ps1` runs, APK alignment and v2/v3 signature. |
| **Desktop** | Linux (ARM64/x64) and macOS (Apple silicon) sources, packaging, CI Linux archive jobs and documentation carry the NativeNT names. Desktop binaries were not compiled or run in this Windows-only environment. |
| **Pending** | No physical ARM64 phone was attached during the build, so on-device runtime, the permission checklist (allow, deny, revoke, Allow all, settings return), first-start trim on a real root, setup options, the 15 wallpapers and their preview picker, theme sync, screen modes, the key bar above Android's keyboard, the RustDesk-style mode bar, in-app update downloads and the Android installer hand-off, the separate keyboard pane, orientation and transitions, low-RAM behavior, lock-screen behavior, gamepad menu navigation, Tiny11 installation and first-start program/LibreOffice install, the virtual camera (including front/back switching, flashlight and FrameServer on the custom kernel), Office LTSC 2021 and LibreOffice installation, and the shared folder still need real-device testing. Linux desktop needs a Linux/Docker build host and macOS needs an Apple-silicon Mac. |
| **Upstream base** | PocketNT commit `6c0e6db`. Upstream feature claims are not re-verified for this fork. |

## Build from source

<details>
<summary><b>Requirements, commands and environment variables</b></summary>

**Requirements:** Android SDK (build-tools 36+, platform 36/37), Android NDK 29, JDK 20 (Java 17 bytecode), Zig
0.14.x, Rust (cargo with `aarch64-linux-android` and `x86_64-linux-android` targets), CMake, Ninja, Python 3, Git and
Bash (Git Bash works on Windows), plus a debug or release keystore.

```bash
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME=/path/to/android-sdk/ndk/29.0.14206865
export JAVA_HOME=/path/to/jdk-20
export POCKETNT_KEYSTORE=/path/to/keystore
export POCKETNT_KS_PASS=android          # default: android
export PATH="/path/to/zig:$PATH"
rustup target add aarch64-linux-android x86_64-linux-android
cargo test --manifest-path rust/Cargo.toml

# Optional: build each part separately
./scripts/build_kernel.sh                # kernel + pntgpu, pntsound, pntsetup (ARM64 device binaries)
./scripts/build_shell.sh                 # pntshell.exe / pntshell64.exe (Windows shell)
./scripts/build_driver.sh                # Direct3D, audio, SxS, UI, GL, Vulkan and camera DLLs (arm64 / x64 / x86) + pntcam.exe

# Build everything and package the APK
./scripts/build_apk.sh                   # -> build-apk/NativeNT.apk
```

| Variable | Purpose |
| --- | --- |
| `POCKETNT_RELEASE=1` | Build the release APK (non-debuggable); sign it with `scripts/sign_apk.sh <keystore>` |
| `POCKETNT_APP_ID=...` | Build with another application ID to install beside the normal app |
| `POCKETNT_KEYSTORE` | Keystore path (debug builds default to `~/.android/debug.keystore`) |
| `POCKETNT_KS_PASS` | Keystore password (default: `android`) |

On Windows, run the scripts from Git Bash and point paths at directories mounted in Git Bash (for example
`/c/Users/you/AppData/Local/Android/Sdk`).

**Desktop builds (beta):**

```bash
# Linux, on Linux with Docker (kernel, drivers and shell built first)
./linux/build_desktop.sh arm64 && ./scripts/pack_linux.sh arm64   # -> build/NativeNT-*-linux-arm64.tar.gz
CPU=x64 ./scripts/build_kernel.sh
./linux/build_desktop.sh x64 && ./scripts/pack_linux.sh x64       # -> build/NativeNT-*-linux-x64.tar.gz

# macOS, on an Apple-silicon Mac with Docker, Rust and Go
./macos/build_linux.sh && ./macos/build_guest.sh && ./macos/build_host.sh
./scripts/pack_macos.sh                                            # -> build/NativeNT.app, build/NativeNT-*-macos-arm64.zip
```

```bash
python3 scripts/check_tree.py            # repository hygiene, strings and translations
python3 scripts/check_api.py ...         # API-level check (also run by build_apk.sh)
python3 scripts/check_images.py          # confirm Microsoft image URLs and sizes
python3 scripts/issue_title.py --test    # issue template checker
python3 -m compileall -q scripts
for f in scripts/*.sh linux/*.sh macos/*.sh; do bash -n "$f"; done
```

**Native setup tool (`pntsetup`)**

```text
pntsetup list    IMAGE
pntsetup install IMAGE EDITION OUT [--edge] [--x86] [--full]
pntsetup add     IMAGE EDITION OUT x86|PART [ROOT]
pntsetup verify  IMAGE EDITION DIR
```

`IMAGE` may be `-` for standard input. `install` writes `total N` and `done N` progress lines. Lite is the default;
`--edge` adds Microsoft Edge, `--x86` adds the 32-bit part, `--full` adds both.

</details>

## Repository layout

<details>
<summary><b>What lives where</b></summary>

| Path | Contents |
| --- | --- |
| `app/` | Android app: Java sources, 25-language strings, icons, monochrome wallpaper |
| `kernel/` | User-mode NT kernel for Android, drivers and platform glue |
| `rust/` | `nativent_fast` no_std crate: NEON/scalar blend rows and SHA-1 for kernel, `pntsetup` and the macOS guest |
| `driver/` | Windows-side DLLs: Direct3D, audio, camera virtual camera, SxS, UI, GL, Vulkan; Android camera daemon |
| `shell/` | Windows shell: desktop, Start, taskbar, notifications, wallpaper |
| `setup/` | Native image reader and unpacker (`pntsetup`, `libpntsetup.so`) |
| `linux/`, `macos/` | Desktop builds (beta): Linux window app, macOS app and VM host, setup, packaging and tests |
| `tests/` | Guest Windows tests and Android test helpers |
| `scripts/` | Build, check, image, wallpaper and release scripts |
| `docs/` | Architecture, development, usage, images, programs, roadmap and more |
| `site/` | Project website sources |
| `build-apk/` | Generated APK output (not tracked) |

</details>

## Acknowledgements

- **PocketNT** by **everettjf** and contributors — the user-mode NT kernel, Windows loader support, syscall layer,
  Direct3D/Vulkan graphics, audio, shell and Android app foundation. Upstream: <https://github.com/everettjf/PocketNT>.
  All upstream copyright, authorship and license notices are retained.
- **Tiny11** and **Tiny11 Builder** by **NTDEV** — the debloated Windows 11 Pro Arm64 image and build tooling.
  Archive: <https://archive.org/details/tiny11_25H2> · Builder: <https://github.com/ntdevlabs/tiny11builder>.
- **Microsoft** for Windows 11 for Arm, its DLLs and Windows imaging formats.
- **libkrun**, **gvproxy**, **MoltenVK** and **Linux 6.12** — the small Linux VM, networking and Metal-backed Vulkan
  pieces bundled with the macOS desktop build.
- **Google** and the **Android Open Source Project** for the platform, NDK and tooling.
- **Zig**, **CMake**, **Ninja** and the open-source tools used to build the native components.
- Everyone who tests NativeNT on real devices, reports issues and sends logs.

## Contributing

Issues and pull requests are welcome on the [NativeNT repository](https://github.com/rapzxcwxcorparation/NativeNT).
Please read [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md) first. When reporting a problem, use
the app's *Help and feedback → Report a problem* menu and attach the generated log.

## License

NativeNT is licensed under the **GNU General Public License v3.0** ([LICENSE](LICENSE)), with the upstream
[additional terms](ADDITIONAL-TERMS.md) for the PocketNT name and icon. NativeNT is the changed version those terms
ask for: a different name, a different icon and application IDs under `com.forhernt` (`com.forhernt.app` on Android,
`com.forhernt.linux` on Linux, `com.forhernt.mac` on macOS).

The license covers this repository's source code only. Windows and third-party programs have their own licenses; a
valid Windows 11 license is required. Tiny11 is distributed by its author on archive.org under the terms of its
upload. NativeNT is not affiliated with or endorsed by Microsoft, Google, Apple, Canonical, the PocketNT authors or
the Tiny11 author. Windows is a trademark of Microsoft, Android of Google, Mac and macOS of Apple, Ubuntu of
Canonical, and Linux of Linus Torvalds.
