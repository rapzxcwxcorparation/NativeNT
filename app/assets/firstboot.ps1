# Runs once on the first Windows start, with the choices made in the app (setup.ini).
# Trims Windows and applies the chosen wallpaper. The marker firstboot.done keeps it from running again.

param(
    [string]$Ini = ''
)

$ErrorActionPreference = 'SilentlyContinue'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not $here) { $here = $PSScriptRoot }
if (-not $Ini) { $Ini = Join-Path $here 'setup.ini' }
$log = Join-Path $here 'firstboot.log'

$config = @{}
if (Test-Path -LiteralPath $Ini) {
    Get-Content -LiteralPath $Ini -ErrorAction SilentlyContinue | ForEach-Object {
        $line = $_.Trim()
        if (-not $line -or $line.StartsWith('#') -or $line.IndexOf('=') -lt 1) { return }
        $at = $line.IndexOf('=')
        $config[$line.Substring(0, $at).Trim()] = $line.Substring($at + 1).Trim()
    }
}

function On([string]$Key, [bool]$Default = $true) {
    if (-not $config.ContainsKey($Key)) { return $Default }
    return $config[$Key] -ne '0'
}

try {
    if (On 'optimize' $true) {
        $script = Join-Path $here 'speedup.ps1'
        if (Test-Path -LiteralPath $script) {
            $opts = @{
                Bloat = (On 'bloat' $true)
                Services = (On 'services' $true)
                Visuals = (On 'visuals' $true)
                Quiet = $true
            }
            Add-Content -LiteralPath $log -Value ('[firstboot] optimizing at ' + (Get-Date -Format s)) -ErrorAction SilentlyContinue
            & $script @opts *>> $log
        }
    }
} catch {
    Add-Content -LiteralPath $log -Value ('[firstboot] optimize failed: ' + $_.Exception.Message) -ErrorAction SilentlyContinue
}

try {
    $chosen = if ($config.ContainsKey('wallpaper')) { $config['wallpaper'] } else { 'nativent' }
    $mono = Join-Path $here 'wallpaper-nativent.jpg'
    $stock = Join-Path $here 'wallpaper-windows.jpg'
    $wall = $mono
    if ($chosen -eq 'windows' -and (Test-Path -LiteralPath $stock)) {
        $wall = $stock
    } elseif ($chosen -match '^w[0-9][0-9]$') {
        $extra = Join-Path $here ('wallpaper-' + $chosen + '.jpg')
        if (Test-Path -LiteralPath $extra) { $wall = $extra }
    }
    if (-not (Test-Path -LiteralPath $wall)) { $wall = $mono }
    if (Test-Path -LiteralPath $wall) {
        Set-ItemProperty -Path 'HKCU:\Control Panel\Desktop' -Name 'WallPaper' -Value $wall -ErrorAction SilentlyContinue
        Set-ItemProperty -Path 'HKCU:\Control Panel\Desktop' -Name 'WallpaperStyle' -Value '10' -ErrorAction SilentlyContinue
        Set-ItemProperty -Path 'HKCU:\Control Panel\Desktop' -Name 'TileWallPaper' -Value '0' -ErrorAction SilentlyContinue
        try {
            Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class NativeNtWallpaper {
    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    public static extern bool SystemParametersInfo(int action, int param, string value, int flags);
}
"@ -ErrorAction SilentlyContinue
            [NativeNtWallpaper]::SystemParametersInfo(20, 0, $wall, 3) | Out-Null
        } catch { }
        & rundll32.exe user32.dll,UpdatePerUserSystemParameters 1, 1 *> $null
        Add-Content -LiteralPath $log -Value ('[firstboot] wallpaper ' + $wall) -ErrorAction SilentlyContinue
    }
} catch {
    Add-Content -LiteralPath $log -Value ('[firstboot] wallpaper failed: ' + $_.Exception.Message) -ErrorAction SilentlyContinue
}

try {
    $chosen = if ($config.ContainsKey('programs')) { $config['programs'] } else { '' }
    if ($chosen) {
        $installer = Join-Path $here 'firstboot-programs.ps1'
        if (Test-Path -LiteralPath $installer) {
            Add-Content -LiteralPath $log -Value ('[firstboot] programs: ' + $chosen) -ErrorAction SilentlyContinue
            & $installer -Ini $Ini -Here $here
        }
    }
} catch {
    Add-Content -LiteralPath $log -Value ('[firstboot] programs failed: ' + $_.Exception.Message) -ErrorAction SilentlyContinue
}
