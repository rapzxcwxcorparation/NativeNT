cmake_minimum_required(VERSION 3.22)
project(forhernt-desktop C CXX)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
# SDL finds what the system has when it runs: X11 or Wayland, PipeWire or PulseAudio, an input method. Nothing of that is linked.
set(SDL_SHARED OFF CACHE BOOL "" FORCE)
set(SDL_STATIC ON CACHE BOOL "" FORCE)
set(SDL_TEST_LIBRARY OFF CACHE BOOL "" FORCE)
set(SDL_CAMERA OFF CACHE BOOL "" FORCE)
add_subdirectory(${SDL_SOURCE} sdl EXCLUDE_FROM_ALL)
add_executable(forhernt-desktop main.cpp setup.cpp text.cpp updates.cpp ../../driver/sound/main.cpp ../../driver/sound/sdl.cpp)
target_include_directories(forhernt-desktop PRIVATE ${STB})
# The version is that of the app for Android.
set(MANIFEST ${CMAKE_CURRENT_SOURCE_DIR}/../../app/AndroidManifest.xml)
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${MANIFEST})
file(STRINGS ${MANIFEST} VERSION_LINE REGEX "versionName=")
string(REGEX REPLACE ".*versionName=\"([^\"]*)\".*" "\\1" VERSION "${VERSION_LINE}")
target_compile_definitions(forhernt-desktop PRIVATE FORHERNT_VERSION="${VERSION}")
target_compile_options(forhernt-desktop PRIVATE -Wall -Wextra -Wno-unused-parameter)
target_link_options(forhernt-desktop PRIVATE -static-libgcc -static-libstdc++ -s)
target_link_libraries(forhernt-desktop PRIVATE SDL3::SDL3-static)

# The process with the computer's Vulkan driver, which every desktop has as libvulkan.so.1. Without that, or without a GPU, it does
# not start, and Direct3D is drawn by the processor.
file(GLOB GPU CONFIGURE_DEPENDS ../../driver/gpu/*.cpp)
add_executable(pntgpu ${GPU})
target_include_directories(pntgpu BEFORE PRIVATE ${VULKAN})
target_compile_options(pntgpu PRIVATE -Wall -Wextra -Wno-unused-parameter -Wno-missing-field-initializers)
target_link_options(pntgpu PRIVATE -static-libgcc -static-libstdc++ -s)
target_link_libraries(pntgpu PRIVATE vulkan pthread)
# The same for Windows programs that draw with Vulkan themselves (driver/vulkan).
add_executable(pntvk ../../driver/vulkan/main.cpp ../../driver/vulkan/triangle.cpp ../../driver/vulkan/server_dispatch.cpp
    ../../driver/vulkan/daemon_loop.cpp ../../driver/vulkan/icd_client.cpp)
target_include_directories(pntvk BEFORE PRIVATE ${VULKAN})
target_compile_options(pntvk PRIVATE -Wall -Wextra -Wno-unused-parameter -Wno-missing-field-initializers -fno-rtti)
target_link_options(pntvk PRIVATE -static-libgcc -static-libstdc++ -s)
target_link_libraries(pntvk PRIVATE vulkan pthread)
