// Programs that start with Windows.
#pragma once
#include <windows.h>

namespace startup {

// Once the desktop is there: starts what programs have asked for in the registry's Run keys, on a thread of its own.
void start();

// Programs chosen in setup for Tiny11: installs them once on the first start, before the taskbar and desktop appear.
// Writes ProgramData\NativeNT\programs.status while it runs, and programs.done when it has finished.
void install_chosen_programs();

// pntcam.exe registers the phone's camera with Windows and keeps the virtual camera alive while the session runs.
void start_camera();

}  // namespace startup
