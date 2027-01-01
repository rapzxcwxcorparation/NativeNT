#include "startup.hpp"
#include <initguid.h>
#include <netlistmgr.h>
#include <psapi.h>
#include <shlwapi.h>
#include <string>

namespace startup {

static const wchar_t *const kExplorer = L"Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\StartupApproved\\";

// Android ends Windows when all apps together have more than 32 processes, so what starts by itself leaves room. Right after
// the start there are more services than later.
static bool room() {
    for (int i = 0; i < 20; ++i, Sleep(2000)) {
        DWORD ids[128], bytes = 0, there = 0;
        if (!EnumProcesses(ids, sizeof ids, &bytes)) return false;
        for (DWORD k = 0; k < bytes / sizeof *ids; ++k) there += ids[k] > 64;  // below are those that only have a name here
        if (there < 18) return true;
    }
    return false;
}

// Task Manager's Startup page turns a program off with an odd number at the start of its value.
static bool turned_off(HKEY root, const wchar_t *list, const wchar_t *name) {
    BYTE v[64];
    DWORD size = sizeof v;
    return !RegGetValueW(root, (std::wstring(kExplorer) + list).c_str(), name, RRF_RT_REG_BINARY, nullptr, v, &size) && size && (v[0] & 1);
}

// What comes with Windows wants to update, install or watch what is not here.
static bool of_windows(const std::wstring &line) {
    wchar_t dir[MAX_PATH];
    GetWindowsDirectoryW(dir, MAX_PATH);
    return StrStrIW(line.c_str(), dir) || StrStrIW(line.c_str(), L"\\Microsoft\\Edge") || StrStrIW(line.c_str(), L"OneDrive");
}

static void run_list(HKEY root, REGSAM view, const wchar_t *approved) {
    HKEY key;
    if (RegOpenKeyExW(root, L"Software\\Microsoft\\Windows\\CurrentVersion\\Run", 0, KEY_READ | view, &key)) return;
    for (DWORD i = 0;; ++i) {
        wchar_t name[256], value[2048], line[4096];
        DWORD n = 256, size = sizeof value - sizeof *value, type = 0;
        const LSTATUS s = RegEnumValueW(key, i, name, &n, nullptr, &type, reinterpret_cast<BYTE *>(value), &size);
        if (s == ERROR_MORE_DATA) continue;
        if (s) break;
        value[size / sizeof *value] = 0;
        if ((type != REG_SZ && type != REG_EXPAND_SZ) || !value[0]) continue;
        if (!ExpandEnvironmentStringsW(value, line, 4096) || of_windows(line) || turned_off(root, approved, name)) continue;
        if (!room()) break;
        STARTUPINFOW si{};
        si.cb = sizeof si;
        PROCESS_INFORMATION pi;
        // The desktop itself is silent about errors such as a missing DLL, and what it starts would be, too.
        if (!CreateProcessW(nullptr, line, nullptr, nullptr, FALSE, CREATE_DEFAULT_ERROR_MODE, nullptr, nullptr, &si, &pi)) continue;
        CloseHandle(pi.hThread);
        CloseHandle(pi.hProcess);
        Sleep(500);
    }
    RegCloseKey(key);
}

// For its first second the network list service says "not connected", and programs that ask only once believe it. On Windows
// the network's icon in the taskbar has asked long before.
static void wake_network_list() {
    if (FAILED(CoInitializeEx(nullptr, COINIT_MULTITHREADED))) return;
    INetworkListManager *list;
    if (SUCCEEDED(CoCreateInstance(CLSID_NetworkListManager, nullptr, CLSCTX_ALL, IID_INetworkListManager, reinterpret_cast<void **>(&list)))) {
        NLM_CONNECTIVITY how;
        list->GetConnectivity(&how);
        list->Release();
    }
    CoUninitialize();
}

// The phone's camera as a Windows camera. Its helper writes the class to the registry and keeps the session's
// virtual camera alive, so it is started with the shell's own rights rather than with a program's limited token.
void start_camera() {
    wchar_t dir[MAX_PATH], path[MAX_PATH];
    UINT n = GetSystemDirectoryW(dir, MAX_PATH);
    if (!n || n >= MAX_PATH || n + 13 >= MAX_PATH) return;
    wsprintfW(path, L"%s\\pntcam.exe", dir);
    if (GetFileAttributesW(path) == INVALID_FILE_ATTRIBUTES) return;
    wchar_t line[] = L"pntcam.exe";
    STARTUPINFOW si{};
    si.cb = sizeof si;
    PROCESS_INFORMATION pi{};
    if (CreateProcessW(path, line, nullptr, nullptr, FALSE, CREATE_NO_WINDOW | CREATE_DEFAULT_ERROR_MODE, nullptr, nullptr, &si, &pi)) {
        CloseHandle(pi.hThread);
        CloseHandle(pi.hProcess);
    }
}

// Where the app keeps its scripts, setup.ini and logs inside Windows.
static std::wstring native_nt_dir() {
    wchar_t dir[MAX_PATH];
    DWORD n = GetEnvironmentVariableW(L"ProgramData", dir, MAX_PATH);
    if (!n || n >= MAX_PATH) lstrcpynW(dir, L"C:\\ProgramData", MAX_PATH);
    return std::wstring(dir) + L"\\NativeNT";
}

// One value from setup.ini, trimmed; empty when the file or the key is missing.
static std::string ini_value(const std::wstring &ini, const std::string &key) {
    HANDLE f = CreateFileW(ini.c_str(), GENERIC_READ, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                           nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (f == INVALID_HANDLE_VALUE) return "";
    char buf[4096];
    DWORD got = 0;
    ReadFile(f, buf, sizeof buf - 1, &got, nullptr);
    CloseHandle(f);
    const std::string text(buf, buf + got);
    size_t at = 0;
    while ((at = text.find(key, at)) != std::string::npos) {
        if (at == 0 || text[at - 1] == '\n' || text[at - 1] == '\r') {
            size_t start = at + key.size(), end = text.find_first_of("\r\n", start);
            std::string value = text.substr(start, end == std::string::npos ? std::string::npos : end - start);
            size_t first = value.find_first_not_of(" \t"), last = value.find_last_not_of(" \t");
            if (first == std::string::npos) return "";
            return value.substr(first, last - first + 1);
        }
        at += key.size();
    }
    return "";
}

// The wallpaper chosen in setup, read from setup.ini: "nativent", "w02".."w14" or "windows".
static std::wstring wanted_wallpaper(const std::wstring &ini) {
    const std::string value = ini_value(ini, "wallpaper=");
    const bool ok = value == "nativent" || value == "windows"
            || (value.size() == 3 && value[0] == 'w' && value[1] >= '0' && value[1] <= '9'
                && value[2] >= '0' && value[2] <= '9');
    if (!ok) return L"nativent";
    return std::wstring(value.begin(), value.end());
}

// Sets the picture before the script runs, so a wall without PowerShell's helper still gets the chosen one now.
static void apply_wallpaper(const std::wstring &base) {
    std::wstring chosen = wanted_wallpaper(base + L"\\setup.ini");
    std::wstring wall = base + L"\\wallpaper-" + chosen + L".jpg";
    if (GetFileAttributesW(wall.c_str()) == INVALID_FILE_ATTRIBUTES) wall = base + L"\\wallpaper-nativent.jpg";
    if (GetFileAttributesW(wall.c_str()) == INVALID_FILE_ATTRIBUTES) return;
    HKEY key = nullptr;
    if (RegCreateKeyExW(HKEY_CURRENT_USER, L"Control Panel\\Desktop", 0, nullptr, 0, KEY_SET_VALUE, nullptr, &key, nullptr))
        return;
    auto put = [&](const wchar_t *name, const std::wstring &value) {
        RegSetValueExW(key, name, 0, REG_SZ, reinterpret_cast<const BYTE *>(value.c_str()),
                       static_cast<DWORD>((value.size() + 1) * sizeof(wchar_t)));
    };
    put(L"WallPaper", wall);
    put(L"WallpaperStyle", L"10");
    put(L"TileWallPaper", L"0");
    RegCloseKey(key);
    SystemParametersInfoW(SPI_SETDESKWALLPAPER, 0, const_cast<wchar_t *>(wall.c_str()), SPIF_UPDATEINIFILE | SPIF_SENDCHANGE);
}

// Writes a small text file whole, so a reader in the app never sees half of it.
static void write_text_file(const std::wstring &path, const std::string &text) {
    const std::wstring part = path + L".new";
    HANDLE f = CreateFileW(part.c_str(), GENERIC_WRITE, FILE_SHARE_READ, nullptr, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (f == INVALID_HANDLE_VALUE) return;
    DWORD done = 0;
    WriteFile(f, text.data(), static_cast<DWORD>(text.size()), &done, nullptr);
    CloseHandle(f);
    MoveFileExW(part.c_str(), path.c_str(), MOVEFILE_REPLACE_EXISTING);
}

static void mark_done(const std::wstring &path) {
    HANDLE marker = CreateFileW(path.c_str(), GENERIC_WRITE, FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr,
                                CREATE_ALWAYS, FILE_ATTRIBUTE_HIDDEN, nullptr);
    if (marker != INVALID_HANDLE_VALUE) CloseHandle(marker);
}

// The Tiny11 programs ticked in setup are installed here, before the taskbar and desktop are made. The loading screen in
// the app reads programs.status; programs.done keeps it from running again once the first start has handled them.
void install_chosen_programs() {
    const std::wstring base = native_nt_dir();
    const std::wstring ini = base + L"\\setup.ini";
    const std::wstring done = base + L"\\programs.done", firstdone = base + L"\\firstboot.done";
    if (GetFileAttributesW(done.c_str()) != INVALID_FILE_ATTRIBUTES) return;
    // A root whose first start was already done by a version that installed these after the desktop keeps its behavior.
    if (GetFileAttributesW(firstdone.c_str()) != INVALID_FILE_ATTRIBUTES) return;
    if (ini_value(ini, "programs=").empty()) return;
    const std::wstring script = base + L"\\firstboot-programs.ps1";
    if (GetFileAttributesW(script.c_str()) == INVALID_FILE_ATTRIBUTES) return;

    wchar_t sys[MAX_PATH];
    UINT n = GetSystemDirectoryW(sys, MAX_PATH);
    if (!n || n >= MAX_PATH) lstrcpynW(sys, L"C:\\Windows\\System32", MAX_PATH);
    std::wstring ps = std::wstring(sys) + L"\\WindowsPowerShell\\v1.0\\powershell.exe";
    const bool full_ps = GetFileAttributesW(ps.c_str()) != INVALID_FILE_ATTRIBUTES;
    if (!full_ps) ps = L"powershell.exe";

    const std::wstring status = base + L"\\programs.status";
    write_text_file(status, "state=starting\nfailed=0\n");
    // Nudge the network list on a helper thread so the installers do not wait for the taskbar to ask it first.
    HANDLE wake = CreateThread(nullptr, 0, [](void *) -> DWORD { wake_network_list(); return 0; }, nullptr, 0, nullptr);
    if (wake) CloseHandle(wake);
    std::wstring line = L"\"" + ps + L"\" -NoProfile -NonInteractive -ExecutionPolicy Bypass -WindowStyle Hidden -File \"" +
                        script + L"\" -Ini \"" + ini + L"\" -Here \"" + base + L"\"";
    STARTUPINFOW si{};
    si.cb = sizeof si;
    PROCESS_INFORMATION pi{};
    const bool started = CreateProcessW(full_ps ? ps.c_str() : nullptr, line.data(), nullptr, nullptr, FALSE,
                                        CREATE_NO_WINDOW | CREATE_DEFAULT_ERROR_MODE, nullptr, nullptr, &si, &pi) != 0;
    if (started) {
        // Downloads and LibreOffice's installer can take many minutes; bounded so one stuck helper cannot hold the desktop forever.
        constexpr DWORD kLongest = 60 * 60 * 1000;
        if (WaitForSingleObject(pi.hProcess, kLongest) == WAIT_TIMEOUT) {
            TerminateProcess(pi.hProcess, 1);
            WaitForSingleObject(pi.hProcess, 5000);
        }
        CloseHandle(pi.hThread);
        CloseHandle(pi.hProcess);
    }
    // The app's loading screen stops waiting for progress once this says the run is over, whatever the outcome.
    write_text_file(status, "state=finished\n");
    mark_done(done);
}

// Runs the setup choices once: trims Windows and sets the wallpaper. The marker keeps it from running on later starts.
static void first_boot() {
    const std::wstring base = native_nt_dir();
    const std::wstring bat = base + L"\\firstboot.bat", ini = base + L"\\setup.ini", done = base + L"\\firstboot.done";
    if (GetFileAttributesW(done.c_str()) != INVALID_FILE_ATTRIBUTES) return;
    if (GetFileAttributesW(bat.c_str()) == INVALID_FILE_ATTRIBUTES || GetFileAttributesW(ini.c_str()) == INVALID_FILE_ATTRIBUTES) return;
    // The wallpaper is immediate; the trim script runs in the background and can take a while.
    apply_wallpaper(base);
    wchar_t cmd[MAX_PATH], line[2048];
    UINT cn = GetSystemDirectoryW(cmd, MAX_PATH);
    if (!cn || cn >= MAX_PATH) lstrcpynW(cmd, L"C:\\Windows\\System32", MAX_PATH);
    wsprintfW(line, L"\"%s\\cmd.exe\" /c \"\"%s\"\"", cmd, bat.c_str());
    STARTUPINFOW si{};
    si.cb = sizeof si;
    PROCESS_INFORMATION pi{};
    if (CreateProcessW(nullptr, line, nullptr, nullptr, FALSE, CREATE_NO_WINDOW | CREATE_DEFAULT_ERROR_MODE, nullptr, nullptr, &si, &pi)) {
        CloseHandle(pi.hThread);
        CloseHandle(pi.hProcess);
        // Marked once launched, not before: a failed start gets another try on the next boot.
        HANDLE marker = CreateFileW(done.c_str(), GENERIC_WRITE, FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr,
                                    CREATE_ALWAYS, FILE_ATTRIBUTE_HIDDEN, nullptr);
        if (marker != INVALID_HANDLE_VALUE) CloseHandle(marker);
    }
}

void start() {
    HANDLE t = CreateThread(nullptr, 0, [](void *) -> DWORD {
        Sleep(2000);  // the desktop first
        wake_network_list();
        start_camera();
        first_boot();
        run_list(HKEY_LOCAL_MACHINE, KEY_WOW64_64KEY, L"Run");
        run_list(HKEY_LOCAL_MACHINE, KEY_WOW64_32KEY, L"Run32");
        run_list(HKEY_CURRENT_USER, 0, L"Run");
        return 0;
    }, nullptr, 0, nullptr);
    if (t) CloseHandle(t);
}

}  // namespace startup
