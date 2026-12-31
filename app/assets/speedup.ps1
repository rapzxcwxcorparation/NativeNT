# NativeNT: makes Windows 11 lighter on a phone.
# Applies registry tweaks, turns off unneeded services, scheduled tasks and built-in bloatware.
# Run through "Speed Up Windows.bat" on the desktop, or by firstboot.ps1 on the first Windows start.

param(
    [bool]$Bloat = $true,
    [bool]$Services = $true,
    [bool]$Visuals = $true,
    [switch]$Quiet
)

$ErrorActionPreference = 'SilentlyContinue'

function Say([string]$Text, [string]$Color = 'Gray') {
    if (-not $Quiet) { Write-Host $Text -ForegroundColor $Color }
}
function Step([string]$Text) {
    Say ''
    Say ('==> ' + $Text) 'White'
}

$script:regApplied = 0
$script:regFailed = 0
$script:regChecks = @()
$script:svcDisabled = 0
$script:svcFailed = 0
$script:taskDisabled = 0
$script:taskTried = 0
$script:appsMatched = 0
$script:appsRemoved = 0
$script:appsFailed = 0
$script:powerOk = 0
$script:fsutilOk = 0
$script:failures = @()

function Failed([string]$What) {
    $script:failures += $What
}

function Set-Value([string]$Path, [string]$Name, [string]$Value, [string]$Kind = 'DWord') {
    $key = $Path.Replace('HKCU:\', 'HKCU\').Replace('HKLM:\', 'HKLM\').Replace('HKCR:\', 'HKCR\')
    $type = 'REG_DWORD'
    if ($Kind -eq 'String') { $type = 'REG_SZ' }
    elseif ($Kind -eq 'ExpandString') { $type = 'REG_EXPAND_SZ' }
    & reg.exe add $key /v $Name /t $type /d $Value /f *> $null
    if ($LASTEXITCODE -eq 0) {
        $script:regApplied++
        $script:regChecks += @{ Key = $key; Name = $Name }
    } else {
        $script:regFailed++
        Failed ('reg ' + $key + ' ' + $Name)
    }
}

function Set-Many([string]$Path, [hashtable]$Values, [string]$Kind = 'DWord') {
    foreach ($name in $Values.Keys) { Set-Value $Path $name ([string]$Values[$name]) $Kind }
}

function Remove-RunValue([string]$Root, [string]$Name) {
    $key = $Root + '\Software\Microsoft\Windows\CurrentVersion\Run'
    & reg.exe delete $key /v $Name /f *> $null
}

function Disable-Service([string[]]$Names) {
    foreach ($name in $Names) {
        $state = & sc.exe query $name 2>$null | Out-String
        if ($LASTEXITCODE -ne 0 -or -not $state) { continue }
        & sc.exe stop $name *> $null
        & sc.exe config $name start= disabled *> $null
        if ($LASTEXITCODE -eq 0) {
            $script:svcDisabled++
            Say ('  ' + $name + ' off') 'DarkGray'
        } else {
            $script:svcFailed++
            Failed ('service ' + $name)
        }
    }
}

function Disable-Task([string[]]$Paths) {
    foreach ($path in $Paths) {
        $script:taskTried++
        & schtasks.exe /Change /TN $path /Disable *> $null
        if ($LASTEXITCODE -eq 0) { $script:taskDisabled++ }
    }
}

Say 'NativeNT - Speed up Windows' 'White'
Say 'Registry, services, scheduled tasks and bloatware trimmed for a phone.'

if ($Visuals) {
    Step 'Visual effects'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\VisualEffects' 'VisualFXSetting' '2'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize' 'EnableTransparency' '0'
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' @{
        'TaskbarAnimations' = '0'
        'ListviewAlphaSelect' = '0'
        'ListviewShadow' = '0'
        'ShowSyncProviderNotifications' = '0'
        'DisallowShaking' = '1'
        'ExtendedUIHoverTime' = '0'
        'TaskbarDa' = '0'
        'EnableSnapAssistFlyout' = '0'
    }
    Set-Many 'HKCU:\Control Panel\Desktop' @{
        'MinAnimate' = '0'
        'DragFullWindows' = '0'
        'MenuShowDelay' = '0'
        'MouseHoverTime' = '0'
        'ForegroundLockTimeout' = '0'
    } 'String'
    Set-Value 'HKCU:\Control Panel\Desktop\WindowMetrics' 'MinAnimate' '0' 'String'
    Set-Value 'HKCU:\Software\Microsoft\Windows\DWM' 'EnableAeroPeek' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Serialize' 'StartupDelayInMSec' '0'
    Say '  animations, transparency and hover delays off' 'DarkGray'
}

if ($Services) {
    Step 'Responsiveness and memory'
    Set-Value 'HKLM:\SYSTEM\CurrentControlSet\Control\PriorityControl' 'Win32PrioritySeparation' '38'
    Set-Value 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager\Memory Management' 'ClearPageFileAtShutdown' '0'
    Set-Value 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager\Memory Management' 'LargeSystemCache' '0'
    Set-Value 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile' 'NetworkThrottlingIndex' '4294967295'
    Set-Value 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile' 'SystemResponsiveness' '0'
    Set-Value 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile' 'NoLazyMode' '1'
    Say '  foreground priority on, network throttling off' 'DarkGray'

    Step 'Background apps and Game DVR'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\BackgroundAccessApplications' 'GlobalUserDisabled' '1'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Search' 'BackgroundAppGlobalToggle' '0'
    Set-Value 'HKCU:\System\GameConfigStore' 'GameDVR_Enabled' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\GameDVR' 'AppCaptureEnabled' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\GameDVR' 'HistoricalCaptureEnabled' '0'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\GameDVR' 'AllowGameDVR' '0'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Edge' 'BackgroundModeEnabled' '0'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Edge' 'StartupBoostEnabled' '0'
    Set-Value 'HKLM:\SOFTWARE\Policies\Google\Chrome' 'BackgroundModeEnabled' '0'
    Say '  background apps, Game DVR and browser background work off' 'DarkGray'

    Step 'Telemetry and privacy'
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\DataCollection' @{
        'AllowTelemetry' = '0'
        'AllowDeviceNameInTelemetry' = '0'
        'DisableEnterpriseAuthProxy' = '1'
        'DisableOneSettingsDownloads' = '1'
        'LimitDiagnosticLogCollection' = '1'
        'LimitDumpCollection' = '1'
    }
    Set-Many 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Policies\DataCollection' @{
        'AllowTelemetry' = '0'
        'AllowTelemetry_1' = '0'
    }
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\System' @{
        'EnableActivityFeed' = '0'
        'PublishUserActivities' = '0'
        'UploadUserActivities' = '0'
        'EnableOneDriveFileSync' = '0'
    }
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\Windows Search' @{
        'AllowCortana' = '0'
        'AllowSearchToUseLocation' = '0'
        'DisableWebSearch' = '1'
        'ConnectedSearchUseWeb' = '0'
    }
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Search' @{
        'BingSearchEnabled' = '0'
        'CortanaConsent' = '0'
        'DisableWebSearch' = '1'
        'ConnectedSearchUseWeb' = '0'
    }
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\AdvertisingInfo' @{
        'Enabled' = '0'
    }
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\UserProfileEngagement' @{
        'ScoobeSystemSettingEnabled' = '0'
    }
    Set-Many 'HKCU:\Software\Microsoft\Siuf\Rules' @{
        'NumberOfSIUFInPeriod' = '0'
        'PeriodInNanoSeconds' = '0'
    }
    Say '  telemetry, suggestions and web search off' 'DarkGray'

    Step 'Services'
    Disable-Service @(
        'SysMain', 'WSearch', 'DiagTrack', 'dmwappushservice', 'MapsBroker', 'RetailDemo',
        'Fax', 'WMPNetworkSvc', 'WerSvc', 'wisvc', 'DoSvc', 'Spooler', 'PrintNotify',
        'XblAuthManager', 'XblGameSave', 'XboxGipSvc', 'XboxNetApiSvc', 'XboxAutoUpdate',
        'TrkWks', 'lfsvc', 'SCardSvr', 'SCPolicySvc', 'storagesensordata', 'diagsvc'
    )
    Say '  unneeded services disabled' 'DarkGray'

    Step 'Scheduled tasks'
    Disable-Task @(
        '\Microsoft\Windows\Application Experience\Microsoft Compatibility Appraiser',
        '\Microsoft\Windows\Application Experience\ProgramDataUpdater',
        '\Microsoft\Windows\Application Experience\StartupAppTask',
        '\Microsoft\Windows\Customer Experience Improvement Program\Consolidator',
        '\Microsoft\Windows\Customer Experience Improvement Program\UsbCeip',
        '\Microsoft\Windows\Customer Experience Improvement Program\Uploader',
        '\Microsoft\Windows\DiskDiagnostic\Microsoft-Windows-DiskDiagnosticDataCollector',
        '\Microsoft\Windows\Feedback\Siuf\DmClient',
        '\Microsoft\Windows\Feedback\Siuf\DmClientOnScenarioDownload',
        '\Microsoft\Windows\Windows Error Reporting\QueueReporting',
        '\Microsoft\Windows\Maintenance\WinSAT',
        '\Microsoft\Windows\CloudExperienceHost\CreateObjectTask',
        '\Microsoft\Windows\Autochk\Proxy',
        '\Microsoft\Windows\Location\Notifications',
        '\Microsoft\Windows\Maps\MapsToastTask',
        '\Microsoft\Windows\Maps\MapsUpdateTask',
        '\Microsoft\Windows\Windows Media Sharing\UpdateLibrary'
    )
    Say '  telemetry and maintenance tasks disabled' 'DarkGray'

    Step 'Startup and disk'
    foreach ($name in @('OneDrive', 'MicrosoftEdgeAutoLaunch', 'Teams', 'Skype', 'Cortana', 'SecurityHealth')) {
        Remove-RunValue 'HKCU' $name
        Remove-RunValue 'HKLM' $name
    }
    Disable-Task @(
        '\Microsoft\Windows\OneDrive\OneDrive Standalone Update Task-S-1-5-21-1000',
        '\Microsoft\Windows\Windows Media Sharing\UpdateLibrary'
    )
    & powercfg.exe /h off *> $null
    if ($LASTEXITCODE -eq 0) { $script:powerOk = 1 } else { Failed 'powercfg hibernation' }
    & fsutil.exe behavior set disablelastaccess 1 *> $null
    if ($LASTEXITCODE -eq 0) { $script:fsutilOk = 1 } else { Failed 'fsutil last access' }
    Say '  startup entries and hibernation trimmed' 'DarkGray'
}

if ($Bloat) {
    Step 'Bloatware and consumer features'
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\CloudContent' @{
        'DisableWindowsConsumerFeatures' = '1'
        'DisableConsumerAccountStateContent' = '1'
        'DisableCloudOptimizedContent' = '1'
    }
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Dsh' 'AllowNewsAndInterests' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' 'ShowSyncProviderNotifications' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' 'Start_TrackProgs' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' 'Start_TrackDocs' '0'
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\ContentDeliveryManager' @{
        'SubscribedContent-338388Enabled' = '0'
        'SubscribedContent-338389Enabled' = '0'
        'SubscribedContent-310093Enabled' = '0'
        'SubscribedContent-353694Enabled' = '0'
        'SubscribedContent-353696Enabled' = '0'
        'SystemPaneSuggestionsEnabled' = '0'
        'SilentInstalledAppsEnabled' = '0'
        'PreInstalledAppsEnabled' = '0'
        'OemPreInstalledAppsEnabled' = '0'
        'SoftLandingEnabled' = '0'
        'RotatingLockScreenOverlayEnabled' = '0'
        'ContentDeliveryAllowed' = '0'
    }
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer' 'EnableDynamicContentInWSB' '0'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\OneDrive' 'DisableFileSyncNGSC' '1'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\OneDrive' 'DisableFileSync' '1'
    & taskkill.exe /f /im OneDrive.exe *> $null

    $bloatPattern = '^(Microsoft\.BingWeather|Microsoft\.BingNews|Microsoft\.BingFinance|Microsoft\.BingSports|Microsoft\.BingSearch|Microsoft\.GetHelp|Microsoft\.Getstarted|Microsoft\.Microsoft3DViewer|Microsoft\.OfficeHub|Microsoft\.MicrosoftSolitaireCollection|Microsoft\.Teams|Microsoft\.OneConnect|Microsoft\.People|Microsoft\.SkypeApp|Microsoft\.Todos|Microsoft\.WindowsFeedbackHub|Microsoft\.WindowsMaps|Microsoft\.WindowsSoundRecorder|Microsoft\.YourPhone|Microsoft\.ZuneMusic|Microsoft\.ZuneVideo|Microsoft\.Xbox|Microsoft\.XboxGameOverlay|Microsoft\.XboxGamingOverlay|Microsoft\.XboxSpeechToTextOverlay|Microsoft\.XboxGameCallableUI|Microsoft\.GamingApp|Microsoft\.Clipchamp|Microsoft\.MixedReality\.Portal|Microsoft\.MicrosoftNews|Microsoft\.PowerAutomateDesktop|Microsoft\.Windows\.Client\.WebExperience|Microsoft\.Windows\.DevHome|Microsoft\.WindowsCommunicationsApps|Microsoft\.MicrosoftStickyNotes|Microsoft\.Bing)'

    $packages = @()
    if (Get-Command Get-AppxPackage -ErrorAction SilentlyContinue) {
        $packages = Get-AppxPackage -AllUsers -ErrorAction SilentlyContinue
        if (-not $packages) { $packages = Get-AppxPackage -ErrorAction SilentlyContinue }
    }
    foreach ($pkg in $packages) {
        if ($pkg.Name -match $bloatPattern -or $pkg.PackageFamilyName -match $bloatPattern) {
            $script:appsMatched++
            if (Get-Command Remove-AppxPackage -ErrorAction SilentlyContinue) {
                try {
                    Remove-AppxPackage -Package $pkg.PackageFullName -ErrorAction Stop
                    $script:appsRemoved++
                    Say ('  removed ' + $pkg.Name) 'DarkGray'
                } catch {
                    $script:appsFailed++
                }
            }
        }
    }
    if (Get-Command Get-AppxProvisionedPackage -ErrorAction SilentlyContinue) {
        $provisioned = Get-AppxProvisionedPackage -Online -ErrorAction SilentlyContinue
        foreach ($pkg in $provisioned) {
            if ($pkg.DisplayName -match $bloatPattern) {
                $script:appsMatched++
                if (Get-Command Remove-AppxProvisionedPackage -ErrorAction SilentlyContinue) {
                    try {
                        Remove-AppxProvisionedPackage -Online -PackageName $pkg.PackageName -ErrorAction Stop | Out-Null
                        $script:appsRemoved++
                        Say ('  removed for new users ' + $pkg.DisplayName) 'DarkGray'
                    } catch {
                        $script:appsFailed++
                    }
                }
            }
        }
    }
    Say ('  built-in bloatware trimmed (' + $script:appsRemoved + '/' + $script:appsMatched + ' removed)') 'DarkGray'
}

Step 'Temporary files'
$paths = @(
    "$env:TEMP\*",
    "$env:WINDIR\Temp\*",
    "$env:LOCALAPPDATA\Temp\*",
    "$env:WINDIR\SoftwareDistribution\Download\*"
)
foreach ($path in $paths) {
    try { Get-ChildItem -Path $path -Force -ErrorAction SilentlyContinue | Remove-Item -Recurse -Force -ErrorAction SilentlyContinue } catch { }
}
Say '  temp files cleared' 'DarkGray'

# Read every value back, so the first-start log shows what really stuck.
$verified = 0
foreach ($check in $script:regChecks) {
    & reg.exe query $check.Key /v $check.Name *> $null
    if ($LASTEXITCODE -eq 0) { $verified++ } else { Failed ('verify ' + $check.Key + ' ' + $check.Name) }
}

Write-Output ('[speedup] registry ' + $script:regApplied + ' set, ' + $verified + '/' + $script:regChecks.Count + ' verified, ' + $script:regFailed + ' failed')
Write-Output ('[speedup] services ' + $script:svcDisabled + ' disabled (' + $script:svcFailed + ' failed), tasks ' + $script:taskDisabled + '/' + $script:taskTried + ' disabled, packages ' + $script:appsRemoved + '/' + $script:appsMatched + ' removed (' + $script:appsFailed + ' failed)')
Write-Output ('[speedup] powercfg=' + $script:powerOk + ' fsutil=' + $script:fsutilOk + ' temp=cleared')
if ($script:failures.Count -gt 0) {
    Write-Output ('[speedup] failed: ' + (($script:failures | Select-Object -First 12) -join '; '))
}

Say ''
Say 'Done. Windows is lighter now. Restart Windows if a service is still stopping.' 'Green'
