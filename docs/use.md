# Use

This page is about phones and tablets. The keys, the clipboard and the files on a computer are on the pages for [Linux](linux.md#the-desktop) and
[the Mac](macos.md#the-app), both in beta.

## Permissions

When NativeNT opens and any permission is missing, a checklist comes first, before setup or the Windows desktop. It has
four items: **Camera**, **Microphone**, **Notifications** and **Phone files**. Tap an item to allow it in Android; **Allow
all** asks for everything still missing, and Phone files opens Android's all-files page on Android 11 and later. A box is
ticked only once Android really allows it, and **Next** turns on when all four are allowed. If a permission is revoked
later in Android Settings, the checklist comes back the next time NativeNT returns to the front. The items say what each
permission is used for: the phone's camera in Windows programs, recording and voice typing, the notice that keeps Windows
running, and the phone's storage as drive D:.

## Touch

| You do | Windows gets |
| --- | --- |
| tap | a click |
| long press, or tap with two fingers | a right click |
| one finger moves | scrolling, or a title bar that is dragged |
| long press, then move | a drag with the left button |
| two fingers | zoom, moving the picture, and scrolling |
| three fingers, up or down | all windows, or the desktop |
| three fingers, left or right | the next window, or the one before |
| tap with three fingers | Start |
| four fingers, left or right | the window to that side of the screen |
| four fingers, up or down | the window larger or smaller |
| tap with four fingers | the notification area |

Three and four fingers work while the picture is not zoomed, and only where Android does not take them for itself: many phones
make a screenshot with three. Their settings can turn that off. The same short list is always available in **Help and feedback**
→ **How to use it by touch**, along with the keyboard, clipboard and Office notes for studying on a phone.

A window that you drag by its title bar to the left or right edge of the screen gets that half of it, unless the screen is upright, and at the
top all of it. Dragged away, it has its size back.

When you tap where text goes, in Edge too, the **built-in Windows keyboard** comes up instead of Android's. It is a 75% PC
keyboard of 84 keys drawn by NativeNT itself: Esc and F1–F12, the number row, the modifiers on both sides, the arrow keys and the
navigation cluster. By default it is compact and translucent, floats over the desktop without reserving any screen space, starts at 82% width
near the bottom, and stays clear of the camera cutout when you drag it to the top or sides: drag its slim header to move it
anywhere. The *Full / Split* chip switches between one
board and two halves for two thumbs; the percentage chip (for example *100%*) opens a slider from 50% to 100% of the screen width so
you can choose how large the floating keyboard is — on small screens it stays at least wide enough for finger-sized keys; the minus chip
folds the keyboard into a small draggable pill with its name, and a tap on the pill brings the keyboard back at the size it had;
*IME* puts it away and opens Android's own keyboard for languages that need one; the × chip hides it. Modifiers stay held while a
finger rests on them and latch for the next key when tapped. Its colours follow the theme of the app.

The **Separate keyboard screen** item in the keyboard's *…* menu (or the switch in **Controls → Keyboard**) puts the keyboard in
its own pane below Windows instead of floating over the desktop. The screen is then divided in two: the Windows desktop gets its
own area above and keeps its full resolution, fitted there with the chosen screen mode (Fit, Full screen, Stretch or 1:1), while the
keyboard fills the lower pane, with no dragging or folding. Closing the keyboard gives the whole screen back to Windows; choose
*Floating keyboard* in the same menu to return to the movable translucent keyboard.

The *Voice* chip in the header types by speaking: tap it, allow the microphone on the first use, and what you say goes into
Windows as typed text with a space between phrases. The header shows what is being heard. It keeps listening until you tap
the stop chip (■), fold, hide or close the keyboard, or leave the app. Android's speech service does the listening and
decides the language; Windows needs no microphone for this, and depending on the phone the speech service may need a
connection.

While **Android's keyboard** is up, a compact key bar floats over the bottom of the desktop above it like RustDesk's: Ctrl, Alt, Shift, Win, *Fn*, a pin and *…*. Ctrl, Alt, Shift and Win stay held in Windows until tapped again, so they work as a chord with Android's keyboard or the extra keys; *Fn* swaps the extra keys for F1 to F12, *…* opens or closes the extra keys (Esc, Tab, Home, End, Ins, Del, PgUp, PgDn, PrtScr, ScrLk, Pause, Menu, Enter, arrows, Ctrl+C, Ctrl+V and Ctrl+S), and the pin keeps the bar on screen after Android's keyboard goes down so the keys still reach Windows. The keys wrap onto more lines as needed; the desktop is not shrunk by the bar, and the bar steps aside for the built-in Windows keyboard.

*Built-in Windows keyboard for typing* in **Controls → Keyboard** turns the automatic switch to the built-in keyboard on or off; off brings back
Android's keyboard when you tap a text field. *Keyboard on its own screen* on the same page chooses the separated two-pane layout
(the same as the keyboard menu's *Separate keyboard screen*). Android's Back closes either keyboard. The same page has two other ways to open the
Android keyboard: *Keyboard button on the screen*, a button that can be drawn to where you like it, and *Android's Back opens the
keyboard*. With the latter, Android's Home leaves NativeNT. If Back is a swipe on your phone, Android takes the first one to show its
bars, and the second opens the keyboard. With a keyboard connected, Back leaves NativeNT as before.

**Keyboard controls** and **Mouse controls** in **Controls** switch NativeNT's touch keyboard and touch mouse on and off; both are on
by default and remembered between sessions. A physical keyboard or mouse always works. **Reset touch controls** in **Controls**
puts the keyboard, mouse, dock and on-screen keys back to their defaults without changing the display or Windows settings.

*Keys on the screen*, in **Controls** or **Controls → Keyboard**, puts single keys on the desktop, such as W, A, S and D for a game. Choose them, and *Put in place* shows them: drag
each to where you want it, and tap it for another size. Then a key is down for as long as a finger is on it, and several work at once, also together with
the virtual mouse. They are hidden while the menu or the keyboard is there. Choose *Keys on the screen* again for others, or to hide them.

![File Explorer on a Pixel 10 Pro](../site/static/images/explorer.jpg)

## Mouse

*Mouse* in **Desktop** or **Controls → Mouse and touchpad** turns touches on the desktop into a trackpad for a pointer drawn over the picture:

| You do | Windows gets |
| --- | --- |
| one finger moves | the pointer moves, faster the faster the finger goes |
| tap | a click where the pointer is |
| long press | the left button held, to drag |
| two fingers move | the wheel, or a zoom of the view |
| two fingers apart or together | zoom |
| tap with two fingers | the right button |
| tap twice away from a pointer that rests | opens what is under the finger |
| three fingers move | panning the view, when zoomed in |

A small floating bar at the bottom of the desktop, like RustDesk's lower toolbar, shows both input modes side by side: **Touch** and **Mouse**, with the active one lit, plus the keyboard and the menu. Tap a mode to switch without opening the side menu. The bar keeps clear of the keyboards, the key bar, the side menu and an external display, lifts above the mouse dock when they would overlap, and fades with the pointer controls until the screen is touched.

A dock with large, easy-to-hit buttons holds the left and right buttons, the wheel and a key that shows or hides Android's
keyboard. The round grip with the arrow folds the dock to one small button; a tap on that brings it back. Drag the grip to
move the dock. *Mouse dock* in **Controls → Mouse and touchpad** hides the dock altogether and shows it again; *Pointer size* and
*Mouse and trackpad for Windows only* are on the same page. Hold a button and slide to drag, drag the wheel to
scroll, down to go on in the page, or hold it to scroll further, and tap the wheel for the middle button. It hides while the keyboard is up. An
outside mouse or pen hides the drawn pointer and points for itself. *Mouse* again goes back to touching the desktop
directly; the choice is remembered. While the mouse is on, the desktop gestures above are replaced by these; three fingers
still pan the view when zoomed in, and a three-finger tap still opens Start (or the menu, when chosen in Display).

## Keyboard, mouse and trackpad

What you connect to the phone works in Windows. On a trackpad two fingers scroll, and moving them apart or together zooms, where the program can
do that. Android keeps some shortcuts for itself; from Android 17 on, Win and Alt+Tab come to Windows.

On the default Windows keyboard, a physical keyboard types with the layout chosen in Android. To use another Windows keyboard,
open **Controls → Keyboard → Additional Windows keyboards**, select the keyboards you want and save. Save your work before restarting Windows.
This uses keyboard files already in Windows and needs no language pack. In a Windows program, press and release **Alt+Shift**
to change languages. Android keeps **Alt+Space**, **Ctrl+Space** and **Meta+Space**.

For paragraph direction in editors that support it, hold **Ctrl** and tap **Right Shift** for right-to-left or **Left Shift**
for left-to-right. The current keyboard stays selected. One Hebrew keyboard is enough.

To also cycle keyboards with Ctrl+Shift, turn on *Ctrl+Shift also switches keyboards within a language* in the same menu.
This option is off by default because it can change the keyboard when you set paragraph direction. For example, with *Hebrew*
and *Hebrew Standard* selected, **Alt+Shift** takes you to Hebrew and **Ctrl+Shift** cycles between the two keyboards.
NativeNT shows the keyboard name after each switch.

*Mouse and trackpad for Windows only* is in **Controls → Mouse and touchpad**. Android then keeps no gestures and no edges of the screen for
itself, and the pointer is the one of the virtual mouse. Choose it again to go back. Games that keep the mouse in their window need this; a
finger can still tap outside of it.

## Game controllers

A controller that is connected to the phone, by Bluetooth or USB, is an Xbox 360 controller to Windows: games find it by themselves, also
when it is connected while they run. Up to four are. The Guide button (or Select) opens NativeNT's menu while Windows owns the pad;
while the menu is open the D-pad walks its groups, switches and rows, A (or the centre of the D-pad) picks or flips one, and B
(or Back) goes back a group or closes the menu. Everything else goes to Windows when the menu is closed.
Shaking works where Android can make the controller shake. Older games that only know the keyboard need a program that turns the one into the other.

## Display

*Display* in the menu has the size of texts and windows, and:

- *How the desktop lies*: in landscape, in portrait, or as the phone is held;
- *Shape of the desktop*: as the screen, or 16:9, 16:10 or 4:3 as on a PC, with black bars beside it;
- the resolution Windows draws in: a lower one makes slow phones and games faster, and is scaled to the screen. On phones Android
  marks as low-RAM, or with 4 GB of RAM or less, NativeNT starts at 75% and with *Zoom with two fingers* off unless you choose otherwise;
- *Screen mode*: *Fit* keeps the whole desktop with black bars when the shapes differ; *Full screen* fills the screen and cuts
  the edges; *Stretch* fills the screen and widens shapes; *1:1* maps one Windows pixel to one screen pixel. It only changes
  the picture on the phone and applies at once, without restarting Windows. With *Zoom with two fingers* on, drag with two
  fingers (or three in Mouse mode) to pan when the picture is larger than the screen;
- *Theme*, for the app, Start, the taskbar and the programs that ask Windows for it: as Android is, light or dark;
- *Zoom with two fingers*: without it they only scroll;
- *Three-finger tap opens menu*: opens NativeNT's menu instead of Start on a three-finger tap, off by default;
- *Keep clear of the camera and the gesture bar*, where they cover a part of the desktop;
- a line that says which GPU draws Windows.

A window that is larger than the screen when it opens is made to fit, if its size can be changed at all.

## Sound

*Volume* in **System** sets how loud Windows programs play, from 0 to 200 %, with 100 %
as the normal level. The normal level is already louder than before, and setting 200 % adds gain for quiet speakers, videos and
voice calls; a soft limiter keeps loud parts from cracking. The level is heard at once while the slider moves, *Cancel* or a tap
outside puts the old level back, and the chosen level is remembered across restarts of Windows. Android's volume keys still set the
phone's own overall loudness.

## First start

The OS choice page already has an **Optimize Windows brutally** box, on by default (shown as *Brutally optimize Windows on
first start* on **Make it yours** with its parts). After the license, setup's **Make it yours** page holds the first-start
choices:

- **First-start trim:** *Brutally optimize Windows on first start* is on by default, with switches for bloatware/ads/apps,
  heavy services/telemetry/background tasks, and lighter effects/faster input. On the first desktop start,
  `ProgramData/NativeNT/firstboot.bat` runs `firstboot.ps1` once, which reads the choices from `setup.ini`, calls
  `speedup.ps1`, logs to `firstboot.log` and applies the wallpaper. It starts after the desktop is visible; the Tiny11
  programs chosen below are installed earlier, before the desktop first opens. `speedup.ps1` sets foreground and MMCSS game/audio
  priority, turns off power throttling, Game DVR, background apps, Copilot, Recall, telemetry, consumer ads and suggestions,
  disables unneeded services, diagnostics, telemetry, update and maintenance tasks, trims built-in bloatware, caps Defender's
  scan CPU at 20 %, stops Store auto-updates, tunes TCP latency and clears temp caches. `firstboot.done` marks the root as
  trimmed, so later starts are left alone. Installing Windows again clears the marker and runs the trim once more for the
  fresh root.
- **Wallpaper:** 15 choices, shown as picture tiles with a large preview of the picked one above them. NativeNT monochrome is
  the default; 13 more dark monochrome designs follow (Ribbons, Tidal, Ridges, Contour, Dunes, Halo, Lattice, Strata, Pulse,
  Mist, Shards, Orbits and Grain), and Windows 11 default is last. Tap any tile to preview it; the picked tile has a dark or
  light accent frame and bold name, and the Windows 11 tile shows the saved Microsoft picture when a Windows root already
  exists (otherwise a drawn blue-bloom stand-in). The chosen design is applied at once by the shell and again by
  `firstboot.ps1`; the monochrome files live in
  `ProgramData/NativeNT/wallpaper-<id>.jpg`. The original `img0.jpg` is saved to `ProgramData/NativeNT/wallpaper-windows.jpg`
  before the monochrome image replaces it. On a root upgraded from 0.5.8 or earlier, where `img0.jpg` was already replaced,
  NativeNT keeps another Microsoft wallpaper left in `Windows\Web\Wallpaper`; if the image has none, the Windows choice
  falls back to monochrome.
- **Programs for Tiny11:** a checklist shown when Tiny11 is the chosen image. LibreOffice (Writer, Calc, Impress) is ticked
  by default, along with Google Chrome and 7-Zip; VLC, Notepad++ and Everything can be ticked too. Before Windows first
  opens its desktop, the shell runs `firstboot-programs.ps1` and waits for it: each ticked program is downloaded from its
  maker, checked against SHA-256, installed, and given desktop and Start shortcuts, so it is already there when the desktop
  appears. The Android loading screen shows the current step ("Preparing…", "Downloading Google Chrome (2 of 6)…",
  "Checking…", "Installing…") from `C:\ProgramData\NativeNT\programs.status`; `programs.done` notes that this first-start
  install ran, with a 60-minute cap so a stuck download cannot hold the desktop forever. The log is
  `C:\ProgramData\NativeNT\programs.log`. LibreOffice is the native ARM64 MSI (about 362 MB) and is the Office alternative
  that runs on Tiny11 without the 32-bit add-on or activation. Stock Windows shows no Tiny11 checklist and installs nothing
  by itself; use **Get programs** there.
- **Theme:** *Follow phone* (default), *Dark* or *Light*, shared by NativeNT and Windows. It applies at once on Android 12 and
  later, or as the desktop opens on older versions, and can be changed later in **Desktop → Display**.

Setup stays upright in portrait; when the desktop opens it turns to landscape (or whatever **Display** says). The loading line
fills completely before the desktop appears, and setup pages and the desktop fade in when Android animations are enabled.

## The menu

The button with three lines in the taskbar opens it. While the taskbar is covered, by a program with the whole screen, say, a pale handle at the left edge does. The first page has four
groups: **Controls**, **Desktop**, **System** and **Maintenance**. Each opens its own page with **Back** at the top.

- **Controls:** *Keyboard controls* and *Mouse controls* master switches, *Keyboard* and *Mouse and touchpad* subpages, *Keys on
  the screen*, and *Reset touch controls*. **Keyboard** holds *Built-in Windows keyboard for typing*, *Keyboard button on the
  screen* (adds a button that opens the keyboard; then the keyboard comes only with it), *Android's Back opens the keyboard*,
  *Additional Windows keyboards* and *Keys on the screen*. **Mouse and touchpad** holds the mouse mode switch, *Mouse and
  trackpad for Windows only*, *Mouse dock* and *Pointer size*.
- **Desktop:** *Get programs*, keyboard and mouse toggles while their controls are on, *Display*, *External screen*, *Window of
  its own*, *Add to Home screen*, *Start on the Home screen* and *Keep the screen on*.
- **System:** *Start among Android's apps*, *Phone storage*, *Windows features*, *32-bit programs* when they are still missing,
  *USB optical drive* while one is connected, *Volume* and *Sleep*.
- **Maintenance:** *App language* (from Android 13 on), *Free up space*, *Install Windows again*, *Check for a new version*,
  *About NativeNT*, the GitHub star card or row, *Help and feedback* and *Log*.

*Free up space* removes Windows' temporary files, what browsers keep of web pages, and what is left of programs that are gone. It says how
much that is before it does so. Your files, programs and logins stay. Windows starts again for it.

*Keep the screen on* does so while NativeNT is in front. While a program plays a video the screen stays on by itself.

*Display* sets how large Windows draws, from 100 to 350 %, once Windows has started again. *How the desktop lies* keeps it in
landscape or in portrait, or turns it with the phone. *External screen* switches the desktop to a connected display.

*Window of its own* turns a program's window into an Android window, with its own card among the recent apps. *Add to Home
screen* makes an icon that starts the program that way.

*App language* is for NativeNT's own menus and messages, from Android 13 on. Windows keeps the language it was installed in.

*Phone storage* asks Android for access and gives Windows the phone's files as drive D:. Without it, files can be opened in
NativeNT from other apps, and handed to them with *Open in Android* and *Share with Android* in Explorer's menu.

*Disc images* (`.iso`): open one in Explorer, and its files are in drive E:. It stays there until you choose *Eject* in the drive's menu or open
another one. Leave the `.iso` where it is meanwhile. Protected video DVDs do not play.

*CD and DVD drives on USB* become drive E: with *USB optical drive* in **System**, which is there while one is connected. Windows
starts again for it. Nobody has tried this with a real drive yet.

*Install Windows again* gives you a new Windows, in another language if you like. What is on the desktop and in Documents,
Downloads, Pictures, Music and Videos stays; programs installed in Program Files, Program Files (x86) and ProgramData stay too,
and NativeNT puts its own files and the Office and speed-up scripts back. Windows' own settings start fresh.

*Help and feedback* → *Report a problem* shows a report about the phone and the last start of Windows. *Save and open GitHub* puts
it into a text file in the phone's `Download/NativeNT` folder, together with the whole logs of the last three starts, to attach to an
issue. It asks in a few words what goes wrong, which becomes the title, and fills in the version, the phone and the language of Windows; *Share* hands the file to another app. Names of your files and web addresses are taken out, and nothing is sent by itself.

## Programs

Download programs with Edge, or on the phone, and open them as on a PC. Take the ARM64 version where there is one, else the one for x64.
32-bit programs run too, since 0.2.5. [Programs that work](programs.md) says what to get.

The menu's **Get programs** button has a *For college* section with **Microsoft Office LTSC 2021** at the top. Tapping it
explains what it needs, offers **32-bit programs** if that add-on is still missing, and starts the installer inside Windows;
once Word, Excel or PowerPoint is found the row says *installed*. On the desktop, **Install Office.bat** does the same.
Either way it installs Microsoft Office LTSC 2021 Professional Plus — Word, Excel and PowerPoint — and activates it through
Microsoft's `ospp.vbs` against KMS servers. It needs about 10 GB free and the **32-bit programs** add-on (about 1.3 GB);
the app adds it from the Windows image, on Tiny11 too, or downloads it from Microsoft's server. The settings, setup files and
logs are in `C:\ProgramData\NativeNT\Office`. Running it again only repeats the activation or puts the shortcuts back. See
[Microsoft Office](programs.md#microsoft-office).

For Tiny11 the *For college* section lists **LibreOffice** instead of Microsoft Office, because it runs natively on ARM64
without the 32-bit add-on and needs no activation. **Get programs** on stock Windows lists both LibreOffice and Microsoft
Office LTSC 2021. LibreOffice installs Writer, Calc and Impress from the native ARM64 MSI (about 362 MB, 15 minutes or so)
and puts their shortcuts on the desktop and in Start. On Tiny11 the same choice can be made before the first start in
**Make it yours**, under **Programs for Tiny11**; the shell installs the ticked programs before the desktop first opens,
shows their progress on the Android loading screen and logs to `C:\ProgramData\NativeNT\programs.log`.

**Speed Up Windows.bat** on the desktop applies the same brutal trim as the first start: animations, transparency,
background apps, Game DVR, power throttling, Copilot/Recall, telemetry, ads, unused services and diagnostic/maintenance
tasks, built-in bloatware, Defender scan CPU cap, Store auto-updates and TCP latency. It does not touch files, programs or
logins. The first-start trim in **Make it yours** runs the same script once automatically; the log is in
`C:\ProgramData\NativeNT\firstboot.log`.

## Camera

Since 0.5.5 the phone's camera is a camera to Windows programs. A Windows program that looks for cameras — the
Camera app, a browser's video call page, Zoom or Teams — finds **NativeNT Camera** beside any other camera and gets 720p
video (the phone's camera falls back to 480p if 720p cannot be opened, and Windows still sees 720p). The first time a
program asks for it, Android asks for camera permission; until you allow it the program gets a black picture. Only one
program has the camera at a time. The picture comes out upright for phone cameras mounted at 0, 90, 180 or 270 degrees, and the
front camera is mirrored as a webcam is.

The phone's front and back cameras both work. **System → Phone camera** chooses which side Windows sees: the front camera
is the default, and turning off *Front camera* switches to the back camera. The same page has *Flashlight*, which keeps
the back camera's flash lit as a torch while a Windows program uses the camera; it is available on the back camera only and
switches off when you return to the front camera. The setting is kept for the next Windows session. A Windows camera
program can also turn the torch or flash on and off through the standard camera flash control (the flash button in the
Windows Camera app). Changing the side or the torch while a program is using the camera takes effect without opening
Android's permission dialog again. The Windows helper `C:\ProgramData\NativeNT\camera.log` records whether the virtual
camera registered and what the camera frame server asked of it when a program opens it. The phone camera is in the
picture, so NativeNT cannot promise every Android device or every program works yet.

## Start, without the desktop

Hold NativeNT's icon and tap *Start*. It lists the programs of Windows as the desktop's Start does, with those pinned there first. A tap opens one in an Android window of its own,
or goes back to the window it has; Windows starts for it if it does not run, and the desktop is not shown. A long press puts the
program on the home screen. *Start on the Home screen* in **Desktop** gives it an icon of its own; until 0.2.7 it had one from the beginning.
*Start among Android's apps* in **System** shows it in the list of apps as well, as until then.
The list comes from Start: it is there after the desktop has started once.

## Files

A double tap opens a file in the best program that is installed: videos and music in VLC, pages and PDFs in Chrome, text in Notepad++ or
Notepad, pictures in NativeNT's own viewer. What nothing here opens goes to Android's apps. **Open with** in the menu of a file lists the
programs, and *Always use it* keeps the choice for the type. An installer that registers its own program for a type is respected.

Android's file manager shows Windows' files, too, also while Windows does not run: **NativeNT** is in its menu with the user's own
folders (`C:\Users\user`), the **Shared** folder and the whole drive C:. Copy, move, rename and delete there as anywhere else; other apps can open and
save files there as well. What is in `C:\Windows` can only be read.

**Shared folder:** `C:\Users\user\Shared` on Windows and the **Shared** folder in Android's file manager are the same folder.
On the Windows side there is a *Shared* shortcut in the Start menu; it is created on first start of this version. Put a file
there in Windows and open it in an Android app that has file access, or the other way round.

## Start and the taskbar

Start searches: type a program's name, in English or in the language of Windows. Its power button shuts Windows down or restarts it.

![The Start menu](../site/static/images/start.jpg)

Windows keeps running when you leave the app. The notification leads back to it, or turns it off.

## A larger screen, a mouse, a keyboard

The desktop takes the size of its window, also on another display. With a keyboard: Alt+Tab, Ctrl+Shift+Esc, and the Windows key with E,
R, D, M, S, N, Tab and the arrows. Android may keep the Windows key for itself.

![The window switcher](../site/static/images/switcher.jpg)

## When Android ends Windows

Every Windows program is a process, and Android allows some 32 of them for all apps together, besides the apps' own. Browsers alone take ten
or more. When there are too many, or when memory runs short, Android ends Windows without a warning. NativeNT says so afterwards; *What to do*
there, and *Help and feedback* → *When Android ends Windows*, open the right pages of Android's settings:

1. **Android 14 and later**: *Disable child process restrictions* in the developer options takes the limit away. Those options are hidden until you tap the
   build number seven times. It is in *About phone*, on some phones in *Software information* or *Version* there.
2. **Battery**: let NativeNT run in the background without restrictions. On Samsung's phones, also keep it out of the sleeping apps. Other makers call it
   *Autostart* or *Background activity*.
3. **Memory**: close other apps, and open fewer programs and tabs at once.

On Android 12L and 13 the first one needs a computer with `adb`, once:

```
adb shell settings put global settings_enable_monitor_phantom_procs false
```

Android 12 has only the limit itself, and may set it back later:

```
adb shell device_config put activity_manager max_phantom_processes 2147483647
```

## When Google Play Protect warns

Play Protect may say that it does not know the app, or even that it is harmful. NativeNT is not in Google Play, and what it does is unusual: it runs
programs that were not made for Android. Its source is public, and every release is built from it.

- Download NativeNT only from its [releases on GitHub](https://github.com/rapzxcwxcorparation/NativeNT/releases/latest). Copies from elsewhere may be changed.
- Each release there names the SHA-256 of its APK. Android itself takes an update only if it is signed with the same key as the one you have.
- Leave Play Protect turned on: it protects you from other apps. Where it lets you, *More details* → *Install anyway* is for this app alone.
- If it blocks NativeNT, please [tell us](https://github.com/rapzxcwxcorparation/NativeNT/issues/new/choose) with a screenshot. We have such blocks looked at by Google.

What the app asks Android for: the network, notifications while Windows runs, the microphone when a program records, the camera when a Windows program opens the phone camera, all files only if you choose *Phone storage*, and permission to install its own updates. It cannot install other apps.

## New versions

Once a day the app asks GitHub whether there is a new NativeNT. GitHub sees that request like a visit to its website; nothing about you or
the phone is added to it. **Maintenance → Check for a new version** turns it off. Which version you have is in **Maintenance → About NativeNT**.
*Update* downloads the new APK inside the app with a progress dialog, verifies its SHA-256 when GitHub's release lists it, checks that it is a newer NativeNT build, and opens Android's installer over the app; no browser is needed. Android asks once to allow installs from NativeNT, and the update continues by itself when you come back from that settings page. The installer still asks for confirmation and accepts only a build signed with the same key. Windows, your programs and files stay: installed programs in Program Files, ProgramData and your user data are kept, and NativeNT's own Windows files plus the desktop's *Install Office.bat* and *Speed Up Windows.bat* are put back if they are missing. Installing Windows again keeps programs too.

## Security

Programs run with the rights of the Android app that hosts them, and nothing more. Inside, NativeNT does not enforce Windows' own
boundaries: file permissions, restricted tokens and app containers are kept but not checked. A browser's sandbox starts, but protects
less than it does on Windows. Do not use NativeNT to open what you do not trust.
