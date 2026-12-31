// Programs that start with Windows.
#pragma once
#include <windows.h>

namespace startup {

// Once the desktop is there: starts what programs have asked for in the registry's Run keys, on a thread of its own.
void start();

// pntcam.exe registers the phone's camera with Windows and keeps the virtual camera alive while the session runs.
void start_camera();

}  // namespace startup
