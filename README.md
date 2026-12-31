# ForHerNT

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Platform: Android ARM64](https://img.shields.io/badge/platform-Android%20ARM64-3ddc84.svg)](#requirements)
[![Android: 10+](https://img.shields.io/badge/Android-10%2B-3ddc84.svg)](#requirements)
[![Version: 0.5.2](https://img.shields.io/badge/version-0.5.2-black.svg)](CHANGELOG.md)

[![Download APK](https://img.shields.io/badge/Download-ForHerNT.apk-black?style=for-the-badge&logo=android&logoColor=white)](https://github.com/rapzxcwxcorparation/ForHerNT/releases/latest/download/ForHerNT.apk)

**Run genuine Windows 11 on an Android phone, natively.**

ForHerNT is an open-source Android app that runs unmodified ARM64 Windows 11 and Windows programs on an ARM64 phone
or tablet. It is built on the user-mode NT kernel of [PocketNT](https://github.com/everettjf/PocketNT) by everettjf
and contributors: Windows programs and Microsoft's own DLLs run inside ordinary Android processes, and the kernel
answers the system calls they make. No virtual machine. No root. No emulation of the CPU for ARM64 code.

ForHerNT is an independent fork with its own name, package (`com.forhernt.app`), icons, visual identity and setup
experience. It is not PocketNT and is not endorsed by or affiliated with the upstream project.

---

## Table of contents

- [Why ForHerNT](#why-forhernt)
- [Choose your Windows image](#choose-your-windows-image)
- [Features](#features)
- [Requirements](#requirements)
- [Installation](#installation)
- [Using ForHerNT](#using-forhernt)
- [How it works](#how-it-works)
- [Project status](#project-status)
- [Building from source](#building-from-source)
- [Repository layout](#repository-layout)
- [Acknowledgements](#acknowledgements)
- [License](#license)

---

## Why ForHerNT

- **Real Windows, not a simulation.** Genuine Windows 11 Pro for ARM64 runs on the phone's CPU. The app contains no
  Windows files; it downloads or imports a Windows image, verifies it, and unpacks only what is needed.
- **No root and no VM.** Everything runs inside the app's own Android processes. Setup takes place on the phone
  itself; a computer is not required.
- **Choice of image.** On first launch you pick either Microsoft's official Windows 11 Pro image or Tiny11, a
  lightweight community build of Windows 11 Pro for ARM64.
- **Light by default.** The default Lite root filesystem includes File Explorer, Command Prompt, PowerShell, Task
  Manager, Registry Editor, Control Panel and Character Map, while leaving out Microsoft Edge and the 32-bit (x86)
  part to save space and setup time.
- **Made for a touch screen.** On-screen keyboard, virtual mouse with dock, gesture controls, display scaling, and
  persistent master switches for keyboard and mouse controls.
- **One consistent look.** Monochrome launcher icon, loading screen, notification icon, app palette, shell accent and
  branded desktop wallpaper.

---

## Choose your Windows image

At the start of setup, ForHerNT asks which Windows you want to install. Both run through the same kernel and shell.

| | **Windows 11** | **Tiny11** |
| --- | --- | --- |
| **Source** | Microsoft | NTDEV, community build |
| **Version** | Windows 11 Pro 26H2 for Arm | Windows 11 Pro 25H2 for Arm (build 26200) |
| **Languages** | 19 | English only |
| **Download size** | 6.3 to 6.7 GB (depending on language) | 5.6 GB (`5,554,755,584` bytes) |
| **Downloaded from** | Microsoft delivery servers | archive.org (`tiny11_25H2_Oct25_arm64.iso`) |
| **Integrity check** | SHA-256 | SHA-1 + MD5 published by archive.org |
| **Image file** | `.esd` | `.iso` (UDF, UEFI-bootable Windows installer image) |
| **32-bit (x86) add-on later** | Yes, from the app | No |
| **Included apps** | Full Windows | No Edge, no OneDrive setup, fewer built-in apps |
| **Layout** | `storage/Download/ForHerNT/` | `storage/Download/ForHerNT/` |

Both options support downloading directly in the app or choosing an image file already on the phone. ForHerNT
validates the exact size and checksum of the file before installing anything. A modified image other than the Tiny11
release listed above is rejected by the stock app; the native `pntsetup` tool can unpack other ARM64 Windows 11 Pro
images from a shell.

> Tiny11 is a community project by NTDEV and is not affiliated with or endorsed by Microsoft or ForHerNT. A valid
> Windows 11 license is required in both cases.

See [The Windows image](docs/windows-image.md) for all official image links and hashes.

---

## Features

### Windows and programs

- Native ARM64 Windows 11 execution without a virtual machine.
- x64 Windows programs through Windows 11 for Arm's Prism translation layer.
- 32-bit (x86) programs when the 32-bit part of Windows is present (official image; can be added after installation).
- Direct3D 11 and OpenGL 3.3 through the phone's GPU via Vulkan; Direct3D 9 and 12 on the processor.
- Sound playback and recording through Android's audio system.
- .NET and .NET Framework, PowerShell, Windows Installer packages, common desktop software and games (see
  [Programs that work](docs/programs.md)).

### Setup and image handling

- Guided first-run setup in 25 app languages.
- Windows UI languages for the official image: 19.
- Direct download from Microsoft with resumable downloads, pause, retry, metered-network warning and notification
  progress.
- Download or install from a local file; copy the official link to download on a computer.
- Exact size and hash verification before installation:
  - SHA-256 for Microsoft images.
  - SHA-1 and MD5 (as published by archive.org) for Tiny11.
- Lite root by default; `--edge`, `--x86`, `--full` and `add x86` are available through the native `pntsetup` tool.
- Import a prebuilt root filesystem (`rootfs.tar`) for advanced testing.
- Asset update stamp (`.forhernt-assets`) so unchanged shell and driver files are not recopied on every start.

### Phone experience

- On-screen keyboard, floating keyboard button, key row and movable screen keys.
- Virtual mouse mode with dedicated left/right/drag controls and scroll wheel.
- **Keyboard controls** and **Mouse controls** master switches in the bar menu: saved persistently, both ON by
  default. Turning them off hides the on-screen controls without affecting physical keyboards or mice.
- Multiple display modes: scaling, custom DPI, stretching, rotation, rounded-corner and cutout clearance.
- Programs can run as Android windows or on the full desktop, with shortcuts on the home screen.
- Phone storage as drive D:, USB optical drives as drive E:, and shared clipboard.
- Monochrome ForHerNT branding throughout: launcher and adaptive icon, Start icon, notification icon, loading
  animation, light/dark palettes, shell accent and desktop wallpaper.

### Under the hood

- Fork updates to keep the build reproducible on Windows, Linux and macOS (Git Bash, CMake, Ninja, Zig, Android
  SDK/NDK).
- API-level check (`scripts/check_api.py`) against the Android platform API definitions on every build.
- Repository checks (`scripts/check_tree.py`) for translations, stray binaries and Windows images.

---

## Requirements

| | |
| --- | --- |
| **Device** | ARM64 phone or tablet |
| **Android** | Android 10 (API 29) or later |
| **Page size** | 4 KB pages required; devices with 16 KB memory pages are detected and rejected at startup |
| **Storage** | About 11 to 12 GB free for the Lite install (download plus installed root) |
| **License** | A valid Windows 11 license |
| **Root** | Not required |
| **Computer** | Not required |

Graphics are drawn through the phone's GPU when the Vulkan driver supports what the Direct3D layer needs, and on
the processor otherwise. The app detects this at startup.

---

## Installation

### From a release

1. [Download `ForHerNT.apk`](https://github.com/rapzxcwxcorparation/ForHerNT/releases/latest/download/ForHerNT.apk) (or pick it from the [Releases](https://github.com/rapzxcwxcorparation/ForHerNT/releases) page) and open it on
   the phone (allow installation from the browser or file manager if Android asks).
2. Choose the Windows image:
   - **Windows 11** - pick one of the official Microsoft languages.
   - **Tiny11** - English-only lightweight image.
3. Accept the license terms.
4. Tap **Download and install** (or **I have the ESD file** / **I have the ISO file** to use a file already on the
   phone).
5. Wait for download, verification and installation. You can use other apps while it runs; interrupted downloads
   resume from where they stopped.

The first desktop start takes a little longer while Windows creates the user profile.

### From source

See [Building from source](#building-from-source). The debug-signed APK is written to:

```text
build-apk/ForHerNT.apk
```

Install it with:

```bash
adb install -r build-apk/ForHerNT.apk
```

---

## Using ForHerNT

| Action | Gesture |
| --- | --- |
| Left click | Tap |
| Right click | Long press |
| Scroll | One finger drag |
| Zoom | Two finger pinch |
| Keyboard | Tap a text field or the keyboard button |
| Menu | Button in the taskbar (or the bar's handle) |
| Virtual mouse | *Mouse* in the bar |

The **Keyboard controls** and **Mouse controls** entries in the bar menu are master switches. Both default to ON and
are remembered between sessions. Physical keyboards and mice always work.

Full guides:

- [Install](docs/install.md)
- [Use](docs/use.md)
- [USB optical drives](docs/usb-optical.md)
- [Programs that work](docs/programs.md)

---

## How it works

![ForHerNT architecture: unmodified Windows programs; Windows' own DLLs; system calls; the user-mode NT kernel, drivers and shell; Android or Linux below](docs/images/architecture.svg)

- **Loading:** `ntdll.dll` and the program are mapped as Windows would map them, then Microsoft's own loader does
  the rest.
- **x64 programs:** Windows DLLs have a second view for x64 callers, still ARM64 code; only the program's own code
  runs through Prism.
- **System calls:** each Windows system call raises a signal; the kernel serves it using call numbers read from the
  DLLs at startup.
- **Processes and memory:** every Windows process is an Android (or Linux) process. Registry, window state and
  shared kernel objects live in memory mapped by all of them; common DLLs are mapped once.
- **Desktop:** icons and folder windows are Microsoft's code. Start, the taskbar and notifications are ForHerNT's
  own shell.
- **Graphics:** Microsoft's Direct3D runtime loads the display driver, which draws with Vulkan.

See [Architecture](docs/architecture.md) for the detailed design. Those documents originate from upstream PocketNT;
read "PocketNT" there as the upstream project.

---

## Project status

- **Version:** `0.5.2` (versionCode `57`)
- **Build:** the full native toolchain (kernel, shell, graphics/audio drivers, `pntsetup`) and the Android APK build
  cleanly from source. The debug-signed APK is 6.9 MB.
- **Verified in this repository:** translation/tree checks, API-level check, APK alignment and signature.
- **Not yet verified:** installation and long-running use on a physical ARM64 phone have not been completed in the
  authoring environment (no device attached). Treat device-specific performance and Tiny11 runtime compatibility as
  pending real-device testing.
- **Upstream base:** PocketNT commit `6c0e6db`; upstream feature claims are not re-verified for this fork.

---

## Building from source

### Requirements

- Android SDK with build-tools 36+ and platform 36/37
- Android NDK 29
- JDK 20 (the app itself targets Java 17 bytecode)
- [Zig](https://ziglang.org) 0.14.x (Windows shell, Direct3D driver, audio, SxS and UI DLLs)
- CMake, Ninja, Python 3, Git and Bash (Git Bash works on Windows)
- A debug or release keystore

### Commands

```bash
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME=/path/to/android-sdk/ndk/29.0.14206865
export JAVA_HOME=/path/to/jdk-20
export POCKETNT_KEYSTORE=/path/to/keystore
export POCKETNT_KS_PASS=android          # default: android
export PATH="/path/to/zig:$PATH"

# Optional: build each part separately
./scripts/build_kernel.sh                # kernel + pntgpu, pntsound, pntsetup (ARM64 device binaries)
./scripts/build_shell.sh                 # pntshell.exe / pntshell64.exe (Windows shell)
./scripts/build_driver.sh                # Direct3D, audio, SxS and UI DLLs (arm64 / x64 / x86)

# Build everything and package the APK
./scripts/build_apk.sh                   # -> build-apk/ForHerNT.apk
```

Environment variables:

| Variable | Purpose |
| --- | --- |
| `POCKETNT_RELEASE=1` | Build the release APK (non-debuggable); sign it with `scripts/sign_apk.sh <keystore>` |
| `POCKETNT_APP_ID=...` | Build with a different application ID to install beside the normal app |
| `POCKETNT_KEYSTORE` | Keystore path (debug builds default to `~/.android/debug.keystore`) |
| `POCKETNT_KS_PASS` | Keystore password (default: `android`) |

On Windows, run the scripts from Git Bash and point the SDK/NDK/JDK paths at Windows-style directories mounted in
Git Bash (for example `/c/Users/you/AppData/Local/Android/Sdk`).

### Checks

```bash
python3 scripts/check_tree.py            # repository hygiene, strings and translations
python3 scripts/check_api.py ...         # API level check (run automatically by build_apk.sh)
python3 scripts/check_images.py          # confirm Microsoft image URLs and sizes
python3 scripts/issue_title.py --test    # issue template checker
python3 -m compileall -q scripts
for f in scripts/*.sh linux/*.sh macos/*.sh; do bash -n "$f"; done
```

### Native setup tool (`pntsetup`)

`pntsetup` is a standalone ARM64 Linux/Android binary that unpacks Windows images (`.esd`, `.wim`, `.iso`):

```text
pntsetup list    IMAGE
pntsetup install IMAGE EDITION OUT [--edge] [--x86] [--full]
pntsetup add     IMAGE EDITION OUT x86|PART [ROOT]
pntsetup verify  IMAGE EDITION DIR
```

`IMAGE` may be `-` to read from standard input. `install` writes progress as `total N` and `done N` lines. Lite is
the default; `--edge` adds Microsoft Edge, `--x86` adds the 32-bit part, `--full` adds both.

---

## Repository layout

| Path | Contents |
| --- | --- |
| `app/` | Android app: Java sources, resources, 25-language strings, icons, monochrome wallpaper |
| `kernel/` | User-mode NT kernel for Android, with drivers and platform glue |
| `driver/` | Windows-side DLLs: Direct3D (`pntd3d`), audio (`pntaudio`), SxS (`pntsxs`), UI (`pntui`), GL, Vulkan |
| `shell/` | Windows shell: desktop, Start, taskbar, notifications, wallpaper and setup integration |
| `setup/` | Native image reader and unpacker (`pntsetup`, `libpntsetup.so`) |
| `linux/`, `macos/` | Upstream desktop builds and scripts (beta, not the focus of this fork) |
| `tests/` | Guest Windows tests (`tests/guest`) and Android test helpers |
| `scripts/` | Build, check, image, wallpaper and release scripts |
| `docs/` | Architecture, development, usage, images, programs, roadmap and more |
| `site/` | Project website sources |
| `build-apk/` | Generated APK output (not tracked) |

---

## Acknowledgements

ForHerNT exists only because of the work of others.

### PocketNT

- **PocketNT** by **everettjf** and all upstream contributors - the user-mode NT kernel, Windows loader support,
  syscall layer, Direct3D/Vulkan graphics, audio, shell and Android app foundation.
- Upstream repository: <https://github.com/everettjf/PocketNT>
- All upstream copyright, authorship and license notices are retained in this repository.

Thank you to every PocketNT contributor and to everyone who reported bugs, tested builds, wrote documentation or
shared the project.

### Tiny11

- **Tiny11** and **Tiny11 Builder** by **NTDEV** - the debloated Windows 11 Pro ARM64 image and the tooling that
  builds it.
- Tiny11 archive: <https://archive.org/details/tiny11_25H2>
- Tiny11 Builder: <https://github.com/ntdevlabs/tiny11builder>

### Other projects and people

- **Microsoft** for Windows 11 for Arm, its DLLs, and the Windows imaging formats.
- **Google** and the **Android Open Source Project** for the platform, NDK and tooling.
- **Zig**, **CMake**, **Ninja** and the open-source tools used to build the native components.
- Everyone who tests ForHerNT on real devices, reports issues and sends logs.

---

## Contributing

Issues and pull requests are welcome on the [ForHerNT repository](https://github.com/rapzxcwxcorparation/ForHerNT). Please read
[CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md) first.

When reporting a problem, use the app's *Help and feedback -> Report a problem* menu and attach the generated log.

---

## License

ForHerNT is licensed under the **GNU General Public License v3.0** ([LICENSE](LICENSE)), with the upstream
[additional terms](ADDITIONAL-TERMS.md) for the PocketNT name and icon. ForHerNT is the changed version those terms
ask for: a different name, a different icon and application ID `com.forhernt.app`.

The license covers the source code in this repository only. Windows and third-party programs you run have their own
licenses; a valid Windows 11 license is required. Tiny11 is distributed by its author on archive.org under the terms
of its upload.

ForHerNT is not affiliated with or endorsed by Microsoft, Google, Apple, Canonical, the PocketNT authors or the
Tiny11 author. Windows is a trademark of Microsoft, Android of Google, Mac and macOS of Apple, Ubuntu of Canonical,
and Linux of Linus Torvalds.
