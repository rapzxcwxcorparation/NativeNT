// pntcam.exe: registers the ForHerNT camera source with Windows and keeps the session's virtual
// camera alive for as long as the shell runs. The frame server (FrameServer) loads pntcam.dll from
// this class's registry entry when a program opens the "ForHerNT Camera" device.
#include <windows.h>

#include <objbase.h>

#include <mfapi.h>
#include <mfidl.h>
#include <mfobjects.h>

#include "defs.hpp"

namespace {

HANDLE g_log = INVALID_HANDLE_VALUE;

void log_line(const wchar_t* text) {
    if (g_log == INVALID_HANDLE_VALUE) return;
    SYSTEMTIME t{};
    GetLocalTime(&t);
    wchar_t line[512];
    int n = wsprintfW(line, L"[%02u:%02u:%02u] %s\r\n", t.wHour, t.wMinute, t.wSecond, text);
    DWORD wrote = 0;
    WriteFile(g_log, line, static_cast<DWORD>(n) * sizeof(wchar_t), &wrote, nullptr);
}

void log_hr(const wchar_t* what, HRESULT hr) {
    wchar_t line[256];
    wsprintfW(line, L"%s: 0x%08lX", what, static_cast<unsigned long>(hr));
    log_line(line);
}

void open_log() {
    wchar_t dir[MAX_PATH], path[MAX_PATH];
    DWORD n = GetEnvironmentVariableW(L"ProgramData", dir, MAX_PATH);
    if (!n || n >= MAX_PATH) lstrcpynW(dir, L"C:\\ProgramData", MAX_PATH);
    lstrcatW(dir, L"\\ForHerNT");
    CreateDirectoryW(dir, nullptr);
    lstrcpynW(path, dir, MAX_PATH);
    lstrcatW(path, L"\\camera.log");
    // Keep the file small: start fresh each run.
    g_log = CreateFileW(path, GENERIC_WRITE, FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr, CREATE_ALWAYS,
                        FILE_ATTRIBUTE_NORMAL, nullptr);
}

bool set_string(HKEY key, const wchar_t* name, const wchar_t* value) {
    return RegSetValueExW(key, name, 0, REG_SZ, reinterpret_cast<const BYTE*>(value),
                          static_cast<DWORD>((lstrlenW(value) + 1) * sizeof(wchar_t))) == ERROR_SUCCESS;
}

bool register_class(const wchar_t* classes_root, const wchar_t* dll) {
    wchar_t clsid[512], server[512];
    wsprintfW(clsid, L"%s\\CLSID\\%s", classes_root, PNT_CAMERA_CLSID_STRING);
    HKEY key = nullptr;
    if (RegCreateKeyExW(HKEY_LOCAL_MACHINE, clsid, 0, nullptr, 0, KEY_WRITE, nullptr, &key, nullptr) != ERROR_SUCCESS) return false;
    bool ok = set_string(key, nullptr, L"ForHerNT Camera Source");
    HKEY server_key = nullptr;
    if (RegCreateKeyExW(key, L"InprocServer32", 0, nullptr, 0, KEY_WRITE, nullptr, &server_key, nullptr) == ERROR_SUCCESS) {
        ok = set_string(server_key, nullptr, dll) && ok;
        ok = set_string(server_key, L"ThreadingModel", L"Both") && ok;
        RegCloseKey(server_key);
    } else {
        ok = false;
    }
    RegCloseKey(key);
    wsprintfW(server, L"%s\\CLSID\\%s", classes_root, PNT_CAMERA_CLSID_STRING);
    return ok;
}

void register_com() {
    wchar_t sysdir[MAX_PATH], wow64[MAX_PATH], dll[MAX_PATH], dll32[MAX_PATH];
    UINT n = GetSystemDirectoryW(sysdir, MAX_PATH);
    if (n && n < MAX_PATH) {
        wsprintfW(dll, L"%s\\pntcam.dll", sysdir);
        bool ok = register_class(L"Software\\Classes", dll);
        // 32-bit programs that activate the source in-process look under WOW6432Node.
        UINT w = GetSystemWow64DirectoryW(wow64, MAX_PATH);
        if (w && w < MAX_PATH) {
            wsprintfW(dll32, L"%s\\pntcam.dll", wow64);
            if (GetFileAttributesW(dll32) != INVALID_FILE_ATTRIBUTES) {
                register_class(L"Software\\Classes\\WOW6432Node", dll32);
            }
        }
        if (ok) log_line(L"COM class registered");
        else log_hr(L"COM class registration failed", HRESULT_FROM_WIN32(GetLastError()));
    } else {
        log_line(L"no system directory");
    }
}

void try_start_service(const wchar_t* name) {
    SC_HANDLE manager = OpenSCManagerW(nullptr, nullptr, SC_MANAGER_CONNECT);
    if (!manager) {
        log_hr(L"OpenSCManager failed", HRESULT_FROM_WIN32(GetLastError()));
        return;
    }
    SC_HANDLE service = OpenServiceW(manager, name, SERVICE_START | SERVICE_QUERY_STATUS);
    if (service) {
        if (!StartServiceW(service, 0, nullptr)) {
            DWORD e = GetLastError();
            if (e != ERROR_SERVICE_ALREADY_RUNNING) {
                wchar_t what[128];
                wsprintfW(what, L"start %s", name);
                log_hr(what, HRESULT_FROM_WIN32(e));
            }
        } else {
            wchar_t what[128];
            wsprintfW(what, L"started %s", name);
            log_line(what);
        }
        CloseServiceHandle(service);
    } else {
        wchar_t what[128];
        wsprintfW(what, L"open service %s", name);
        log_hr(what, HRESULT_FROM_WIN32(GetLastError()));
    }
    CloseServiceHandle(manager);
}

struct IMFVirtualCameraLocal : public IMFAttributes {
    virtual HRESULT STDMETHODCALLTYPE AddDeviceSourceInfo(LPCWSTR DeviceSourceInfo) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddProperty(const void* pKey, ULONG Type, const BYTE* pbData, ULONG cbData) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddRegistryEntry(LPCWSTR EntryName, LPCWSTR SubkeyPath, DWORD dwRegType,
                                                       const BYTE* pbData, ULONG cbData) = 0;
    virtual HRESULT STDMETHODCALLTYPE Start(IMFAsyncCallback* pCallback) = 0;
    virtual HRESULT STDMETHODCALLTYPE Stop() = 0;
    virtual HRESULT STDMETHODCALLTYPE Remove() = 0;
    virtual HRESULT STDMETHODCALLTYPE GetMediaSource(IMFMediaSource** ppMediaSource) = 0;
    virtual HRESULT STDMETHODCALLTYPE SendCameraProperty(REFGUID propertySet, ULONG propertyId, ULONG propertyFlags,
                                                         void* propertyPayload, ULONG propertyPayloadLength,
                                                         ULONG* dataWritten) = 0;
};

using CreateVirtualCameraFn = HRESULT(WINAPI*)(int type, int lifetime, int access, LPCWSTR friendlyName,
                                               LPCWSTR sourceId, const GUID* categories, ULONG categoryCount,
                                               IMFVirtualCameraLocal** camera);

}  // namespace

int WINAPI wWinMain(HINSTANCE, HINSTANCE, PWSTR, int) {
    HANDLE single = CreateMutexW(nullptr, TRUE, L"Local\\ForHerNT.Camera");
    if (single && GetLastError() == ERROR_ALREADY_EXISTS) return 0;

    open_log();
    log_line(L"pntcam starting");
    register_com();

    // The frame server and the capability service must be running before a camera can be created.
    try_start_service(L"FrameServer");
    try_start_service(L"FrameServerMonitor");
    try_start_service(L"camsvc");

    const HRESULT co = CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    const HRESULT mf = MFStartup(MF_VERSION, MFSTARTUP_FULL);
    if (FAILED(co)) log_hr(L"CoInitializeEx", co);
    if (FAILED(mf)) log_hr(L"MFStartup", mf);

    CreateVirtualCameraFn create = nullptr;
    IMFVirtualCameraLocal* camera = nullptr;
    for (unsigned attempt = 0;; ++attempt) {
        if (!create) {
            HMODULE group = LoadLibraryW(L"mfsensorgroup.dll");
            if (group) create = reinterpret_cast<CreateVirtualCameraFn>(reinterpret_cast<void*>(GetProcAddress(group, "MFCreateVirtualCamera")));
            if (!create && (attempt < 3 || attempt % 30 == 0)) log_line(L"mfsensorgroup.dll has no MFCreateVirtualCamera");
        }
        if (create) {
            HRESULT hr = create(0 /* SoftwareCameraSource */, 0 /* Session */, 0 /* CurrentUser */,
                                L"ForHerNT Camera", PNT_CAMERA_CLSID_STRING, nullptr, 0, &camera);
            if (SUCCEEDED(hr) && camera) {
                hr = camera->Start(nullptr);
                if (SUCCEEDED(hr)) {
                    log_line(L"virtual camera live");
                    break;
                }
                log_hr(L"virtual camera Start", hr);
                camera->Release();
                camera = nullptr;
            } else if (attempt < 5 || attempt % 30 == 0) {
                log_hr(L"MFCreateVirtualCamera", hr);
            }
        }
        Sleep(attempt < 10 ? 1000 : 5000);
    }

    // The camera lives as long as this process holds it.
    for (;;) Sleep(10000);
    return 0;
}
