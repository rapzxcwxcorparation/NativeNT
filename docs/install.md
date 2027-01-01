# Install

This page is about phones and tablets, where NativeNT needs nothing else: no computer, no adb, no root. For computers there are desktop builds,
with pages of their own: [Linux](linux.md) and [the Mac](macos.md).

## What you need

- An **arm64 phone or tablet with Android 10 or later**. Android's settings say which version it is, under *About phone*.
- At least **3 GB of RAM** and **11 GB of free space** for Windows (Lite install); **6 GB of RAM** and **22 GB or more** are recommended for
  browsing and Office. Tiny11 needs about 14 GB free while installing.
- A Vulkan GPU is recommended; without one Windows draws in software and feels slow.
- A **license for Windows 11**.

Before the setup starts, NativeNT checks the phone: Android 10 or later, arm64, 4 KB memory pages, at least 3 GB of RAM and 11 GB free
space are required, 6 GB of RAM and 22 GB free space only give a warning, and a phone without a Vulkan GPU gets a warning too. Phones
with memory pages of 16 KB cannot run Windows, and the check stops there. The graphics are drawn with the phone's GPU if it fits, and
with the processor if not. The app finds out by itself.

The app contains no Windows files. It gets them from Microsoft.

## Step by step

1. Download `NativeNT.apk` from the [NativeNT releases](https://github.com/rapzxcwxcorparation/NativeNT/releases/latest) and open it on the phone.
   Android asks first whether your browser may install apps.
2. Allow NativeNT's four permissions on the checklist: Camera, Microphone, Notifications and Phone files. **Allow all**
   asks for them in turn (Phone files opens Android's all-files page on Android 11 and later); **Next** turns on once every
   box is ticked. The checklist comes back whenever a permission is missing again.
3. Choose **Windows 11** (Microsoft's official image, 19 languages) or **Tiny11** (English-only, smaller), then accept Microsoft's terms.
   The app checks the phone first, as above. The choice page also has **Optimize Windows brutally**, on by default.
4. On **Make it yours**, pick the one-time first-start trim options, one of the 15 wallpapers (NativeNT monochrome, 13
   more monochrome designs, or Windows 11 default) from the picture tiles — the large preview above them changes as you tap —
   and the theme (follow phone, dark or light). With Tiny11, tick the programs to install on first start: LibreOffice,
   Chrome, 7-Zip, VLC, Notepad++ and Everything. The theme can be changed later in Display.
5. Tap *Download and install*. The app downloads Windows from Microsoft's server (or from the archive for Tiny11), checks its size and
   hash and installs it. Setup keeps running in the background while you use other apps, and a download that was interrupted goes on
   where it stopped. When it finishes, the Windows desktop opens straight away.

If you would rather download on a computer, *Copy link* has the address, and *Choose file* takes the file. The app also looks for the
ISO in your phone's `Download/NativeNT` folder: save it there under the name the app shows and it is picked up without a file picker.
[The Windows image](windows-image.md) has the details.

Installing **Office LTSC 2021** needs an extra 1.3 GB or so, for the 32-bit part of Windows. Both the official Microsoft image and
Tiny11 can add it from the NativeNT menu (*32-bit programs*); the app takes the files from the Windows image (the Tiny11 ISO or
Microsoft's server). **LibreOffice** is the Office alternative built for Tiny11: its native ARM64 MSI needs no 32-bit add-on
and no activation, installs from **Get programs** on either image, and can be ticked under **Programs for Tiny11** to install
before the first desktop opens. It provides Writer, Calc and Impress and opens Microsoft Office documents.

The first start takes longer, since Windows creates its accounts and, on Tiny11, the shell fetches and installs the ticked
programs before creating the taskbar and desktop. The Android loading screen shows each step ("Downloading Google Chrome
(2 of 6)…", "Checking…", "Installing…") from `C:\ProgramData\NativeNT\programs.status` and the desktop opens only after the
install finished or the 60-minute cap was reached; the log is `C:\ProgramData\NativeNT\programs.log`. Once the desktop is
there, the chosen first-start trim runs once (`C:\ProgramData\NativeNT\firstboot.log`). Windows keeps running with the screen
off, and shows again over the lock screen when you wake the phone.

## Afterwards

- [How to use it](use.md): touch, keyboard, mouse, camera, shared folder, Windows keyboard, files, windows of their own
- [Programs that work](programs.md), and how to install each. The website has [the programs list](programs.md)
- Take a program's ARM64 version where there is one, else the x64 one. 32-bit programs run too, since 0.2.5

## Update

Install the new APK over the old one. Windows, your programs and your files stay. The [changelog](../CHANGELOG.md) says when something new
needs *Install Windows again*.

## If it does not work

Three things that many reports turn out to be:

- **Slow drawing.** Without the phone's GPU, Windows' own software renderer draws. The first lines of a log say `without the GPU` then, and what
  the GPU lacks. That Task Manager shows no GPU does not mean that it is not used.
- **Windows is gone after a while.** Android ended it to get memory back. Close other apps before a browser is opened, and see
  [When Android ends Windows](use.md#when-android-ends-windows).
- **An installer fails.** Many installers are 32-bit programs, also those of 64-bit programs. They need NativeNT 0.2.5 or later, and a Windows
  that was installed with it.

*Help and feedback* → *Report a problem* → *Save and open GitHub* puts a log into the phone's `Download/NativeNT` folder and opens the page for
a new [issue](https://github.com/rapzxcwxcorparation/NativeNT/issues/new/choose): attach the file there. NativeNT is developed on two phones, a Pixel 10 Pro and a Pixel 6, so reports from others help most.
Nothing is sent by itself.
