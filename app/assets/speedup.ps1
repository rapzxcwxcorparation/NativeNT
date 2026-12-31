# ForHerNT: makes Windows lighter and quicker on a phone: fewer animations,
# no background apps, and the services that only cost memory are turned off.
# Run through "Speed Up Windows.bat" on the desktop.

$ErrorActionPreference = 'SilentlyContinue'

function Say([string]$Text, [string]$Color = 'Gray') { Write-Host $Text -ForegroundColor $Color }
function Step([string]$Text) { Say ''; Say ('==> ' + $Text) 'White' }

function Set-Value([string]$Path, [string]$Name, $Value, [string]$Type = 'DWord') {
    try {
        if (-not (Test-Path -LiteralPath $Path)) { New-Item -Path $Path -Force | Out-Null }
        Set-ItemProperty -LiteralPath $Path -Name $Name -Value $Value -Type $Type -Force
    } catch { }
}

Say 'ForHerNT - Speed up Windows' 'White'
Say 'Turns off animations, background apps and services that Windows does not need here.'

Step 'Visual effects'
$fx = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\VisualEffects'
Set-Value $fx 'VisualFXSetting' 2
Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize' 'EnableTransparency' 0
Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' 'TaskbarAnimations' 0
Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' 'ListviewAlphaSelect' 0
Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' 'ListviewShadow' 0
Set-Value 'HKCU:\Control Panel\Desktop' 'MinAnimate' '0' 'String'
Set-Value 'HKCU:\Control Panel\Desktop' 'DragFullWindows' '0' 'String'
Set-Value 'HKCU:\Control Panel\Desktop' 'MenuShowDelay' '0' 'String'
Set-Value 'HKCU:\Control Panel\Desktop\WindowMetrics' 'MinAnimate' '0' 'String'
Set-Value 'HKCU:\Software\Microsoft\Windows\DWM' 'EnableAeroPeek' 0
Say '  animations and transparency off' 'DarkGray'

Step 'Background apps and Game DVR'
Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\BackgroundAccessApplications' 'GlobalUserDisabled' 1
Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Search' 'BackgroundAppGlobalToggle' 0
Set-Value 'HKCU:\System\GameConfigStore' 'GameDVR_Enabled' 0
Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\GameDVR' 'AppCaptureEnabled' 0
Say '  background apps and game recording off' 'DarkGray'

Step 'Browser background work'
Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Edge' 'BackgroundModeEnabled' 0
Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Edge' 'StartupBoostEnabled' 0
Say '  Edge stays closed when its window is closed' 'DarkGray'

Step 'Services'
$services = @('SysMain', 'WSearch', 'DiagTrack', 'dmwappushservice', 'MapsBroker', 'RetailDemo', 'Fax', 'WMPNetworkSvc')
foreach ($name in $services) {
    $q = & sc.exe query $name 2>$null | Out-String
    if ($LASTEXITCODE -ne 0) { continue }
    & sc.exe stop $name 2>$null | Out-Null
    & sc.exe config $name start= disabled 2>$null | Out-Null
    Say ('  ' + $name + ' turned off') 'DarkGray'
}

Step 'Network and multimedia'
& reg.exe add 'HKLM\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile' /v NetworkThrottlingIndex /t REG_DWORD /d 0xffffffff /f 2>$null | Out-Null
& reg.exe add 'HKLM\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile' /v SystemResponsiveness /t REG_DWORD /d 0 /f 2>$null | Out-Null
Say '  network throttling off' 'DarkGray'

Say ''
Say 'Done. Windows is lighter now. Restart Windows so the services stay off.' 'Green'
