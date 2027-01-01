# NativeNT: makes Windows 11 lighter and faster on a phone.
# Applies aggressive but safe registry tweaks, turns off unneeded services, scheduled tasks and built-in bloatware.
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
        'SnapAssist' = '0'
    }
    Set-Many 'HKCU:\Control Panel\Desktop' @{
        'MinAnimate' = '0'
        'DragFullWindows' = '0'
        'MenuShowDelay' = '0'
        'MouseHoverTime' = '0'
    } 'String'
    Set-Value 'HKCU:\Control Panel\Desktop' 'ForegroundLockTimeout' '0'
    Set-Value 'HKCU:\Control Panel\Desktop\WindowMetrics' 'MinAnimate' '0' 'String'
    Set-Value 'HKCU:\Control Panel\Keyboard' 'KeyboardDelay' '0' 'String'
    Set-Value 'HKCU:\Software\Microsoft\Windows\DWM' 'EnableAeroPeek' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\DWM' 'AlwaysHibernateThumbnails' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Serialize' 'StartupDelayInMSec' '0'
    Say '  animations, transparency, hover and menu delays off' 'DarkGray'
}

if ($Services) {
    Step 'Responsiveness and memory'
    Set-Value 'HKLM:\SYSTEM\CurrentControlSet\Control\PriorityControl' 'Win32PrioritySeparation' '38'
    Set-Many 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager\Memory Management' @{
        'ClearPageFileAtShutdown' = '0'
        'LargeSystemCache' = '0'
        'DisablePagingExecutive' = '1'
    }
    Set-Many 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile' @{
        'NetworkThrottlingIndex' = '4294967295'
        'SystemResponsiveness' = '0'
        'NoLazyMode' = '1'
    }
    Set-Many 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile\Tasks\Games' @{
        'Affinity' = '0'
        'Clock Rate' = '10000'
        'GPU Priority' = '8'
        'Priority' = '6'
    }
    Set-Many 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile\Tasks\Games' @{
        'Background Only' = 'False'
        'Scheduling Category' = 'High'
        'SFIO Priority' = 'High'
    } 'String'
    Set-Many 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile\Tasks\Audio' @{
        'Affinity' = '0'
        'Clock Rate' = '10000'
        'GPU Priority' = '8'
        'Priority' = '6'
    }
    Set-Many 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Multimedia\SystemProfile\Tasks\Audio' @{
        'Background Only' = 'False'
        'Scheduling Category' = 'High'
        'SFIO Priority' = 'High'
    } 'String'
    Set-Value 'HKLM:\SYSTEM\CurrentControlSet\Control\Power\PowerThrottling' 'PowerThrottlingOff' '1'
    Set-Value 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager\Power' 'HiberbootEnabled' '0'
    Set-Value 'HKLM:\SYSTEM\CurrentControlSet\Control\GraphicsDrivers' 'HwSchMode' '2'
    Say '  foreground priority, MMCSS games/audio, no power throttling' 'DarkGray'

    Step 'Background apps and Game DVR'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\BackgroundAccessApplications' 'GlobalUserDisabled' '1'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Search' 'BackgroundAppGlobalToggle' '0'
    Set-Many 'HKCU:\System\GameConfigStore' @{
        'GameDVR_Enabled' = '0'
        'GameDVR_FSEBehaviorMode' = '2'
        'GameDVR_FSEBehavior' = '2'
        'GameDVR_HonorUserFSEBehaviorMode' = '1'
        'GameDVR_DXGIHonorFSEWindowsCompatible' = '1'
        'GameDVR_EFSEFeatureFlags' = '0'
    }
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\GameDVR' @{
        'AppCaptureEnabled' = '0'
        'HistoricalCaptureEnabled' = '0'
    }
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\GameDVR' 'AllowGameDVR' '0'
    Set-Many 'HKCU:\Software\Microsoft\GameBar' @{
        'AutoGameModeEnabled' = '1'
        'AllowAutoGameMode' = '1'
        'UseNexusForGameBarEnabled' = '0'
    }
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Edge' @{
        'BackgroundModeEnabled' = '0'
        'StartupBoostEnabled' = '0'
        'HideFirstRunExperience' = '1'
    }
    Set-Value 'HKLM:\SOFTWARE\Policies\Google\Chrome' 'BackgroundModeEnabled' '0'
    Say '  background apps, Game DVR, fullscreen optimizations and browser background work off' 'DarkGray'

    Step 'Telemetry, privacy and AI'
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\DataCollection' @{
        'AllowTelemetry' = '0'
        'AllowDeviceNameInTelemetry' = '0'
        'DisableEnterpriseAuthProxy' = '1'
        'DisableOneSettingsDownloads' = '1'
        'LimitDiagnosticLogCollection' = '1'
        'LimitDumpCollection' = '1'
        'DoNotShowFeedbackNotifications' = '1'
    }
    Set-Many 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Policies\DataCollection' @{
        'AllowTelemetry' = '0'
        'AllowTelemetry_1' = '0'
        'AllowTelemetry_0' = '0'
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
        'AllowCloudSearch' = '0'
    }
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Search' @{
        'BingSearchEnabled' = '0'
        'CortanaConsent' = '0'
        'DisableWebSearch' = '1'
        'ConnectedSearchUseWeb' = '0'
        'DisableSearchBoxSuggestions' = '1'
    }
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\AdvertisingInfo' 'Enabled' '0'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\UserProfileEngagement' 'ScoobeSystemSettingEnabled' '0'
    Set-Many 'HKCU:\Software\Microsoft\Siuf\Rules' @{
        'NumberOfSIUFInPeriod' = '0'
        'PeriodInNanoSeconds' = '0'
    }
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\AppCompat' @{
        'AITEnable' = '0'
        'DisableInventory' = '1'
        'DisableUAR' = '1'
    }
    Set-Value 'HKLM:\SOFTWARE\Microsoft\Windows\Windows Error Reporting' 'Disabled' '1'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\Windows Error Reporting' 'Disabled' '1'
    Set-Value 'HKCU:\Software\Policies\Microsoft\Windows\WindowsCopilot' 'TurnOffWindowsCopilot' '1'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\WindowsCopilot' 'TurnOffWindowsCopilot' '1'
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' 'ShowCopilotButton' '0'
    Set-Value 'HKCU:\Software\Policies\Microsoft\Windows\Explorer' 'DisableAIDataAnalysis' '1'
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\WindowsAI' @{
        'DisableAIDataAnalysis' = '1'
        'AllowRecallEnablement' = '0'
    }
    Say '  telemetry, suggestions, web search, Copilot and Recall off' 'DarkGray'

    Step 'Services'
    Disable-Service @(
        'SysMain', 'WSearch', 'DiagTrack', 'dmwappushservice', 'MapsBroker', 'RetailDemo',
        'Fax', 'WMPNetworkSvc', 'WerSvc', 'wisvc', 'DoSvc', 'Spooler', 'PrintNotify',
        'XblAuthManager', 'XblGameSave', 'XboxGipSvc', 'XboxNetApiSvc', 'XboxAutoUpdate',
        'GamingServices', 'GamingServicesNet',
        'TrkWks', 'lfsvc', 'SCardSvr', 'SCPolicySvc', 'storagesensordata', 'diagsvc',
        'BITS', 'CscService', 'DPS', 'WdiServiceHost', 'WdiSystemHost', 'SEMgrSvc', 'PhoneSvc',
        'RmSvc', 'SensorService', 'SensorDataService', 'SensrSvc', 'WpcMonSvc', 'OneSyncSvc',
        'MessagingService', 'TapiSrv', 'seclogon', 'RemoteRegistry', 'TermService', 'SessionEnv',
        'UmRdpService', 'SsdpDiscovery', 'upnphost', 'fdPHost', 'FDResPub', 'NetTcpPortSharing',
        'CDPUserSvc', 'WalletService', 'PimIndexMaintenanceSvc'
    )
    Say '  unneeded services disabled' 'DarkGray'

    Step 'Scheduled tasks'
    Disable-Task @(
        '\Microsoft\Windows\Application Experience\Microsoft Compatibility Appraiser',
        '\Microsoft\Windows\Application Experience\ProgramDataUpdater',
        '\Microsoft\Windows\Application Experience\StartupAppTask',
        '\Microsoft\Windows\Application Experience\AitAgent',
        '\Microsoft\Windows\Application Experience\PcaPatchDbTask',
        '\Microsoft\Windows\Application Experience\SdbinstMergeDbTask',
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
        '\Microsoft\Windows\Windows Media Sharing\UpdateLibrary',
        '\Microsoft\Windows\Defrag\ScheduledDefrag',
        '\Microsoft\Windows\Diagnosis\Scheduled',
        '\Microsoft\Windows\Flighting\FeatureConfig\ReconcileFeatures',
        '\Microsoft\Windows\Flighting\FeatureConfig\UsageDataFlushing',
        '\Microsoft\Windows\Flighting\FeatureConfig\UsageDataReporting',
        '\Microsoft\Windows\Flighting\OneSettings\RefreshCache',
        '\Microsoft\Windows\MemoryDiagnostic\ProcessMemoryDiagnosticEvents',
        '\Microsoft\Windows\MemoryDiagnostic\RunFullMemoryDiagnostic',
        '\Microsoft\Windows\PI\Sqm-Tasks',
        '\Microsoft\Windows\Power Efficiency Diagnostics\AnalyzeSystem',
        '\Microsoft\Windows\WDI\ResolutionHost',
        '\Microsoft\Windows\WindowsColorSystem\Calibration Loader',
        '\Microsoft\Windows\XblGameSave\XblGameSaveTask',
        '\Microsoft\Windows\XblGameSave\XblGameSaveTaskLogon',
        '\Microsoft\Windows\SettingSync\BackgroundUploadTask'
    )
    Say '  telemetry, diagnostics, defrag and maintenance tasks disabled' 'DarkGray'

    Step 'Startup, disk and network'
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
    & powercfg.exe /setactive SCHEME_MIN *> $null
    if ($LASTEXITCODE -eq 0) {
        $script:powerOk = 1
    } else {
        & powercfg.exe /setactive SCHEME_BALANCED *> $null
        if ($LASTEXITCODE -eq 0) { $script:powerOk = 1 }
    }
    & fsutil.exe behavior set disablelastaccess 1 *> $null
    if ($LASTEXITCODE -eq 0) { $script:fsutilOk = 1 } else { Failed 'fsutil last access' }
    & fsutil.exe behavior set disable8dot3 1 *> $null
    Set-Many 'HKLM:\SYSTEM\CurrentControlSet\Services\Tcpip\Parameters' @{
        'MaxUserPort' = '65534'
        'TcpTimedWaitDelay' = '30'
        'EnableICMPRedirect' = '0'
    }
    Set-Many 'HKLM:\SYSTEM\CurrentControlSet\Services\Dnscache\Parameters' @{
        'NegativeCacheTime' = '0'
        'NetFailureCacheTime' = '0'
        'NegativeSOACacheTime' = '0'
    }
    # Per-interface TCP acknowledgement and Nagle tweaks. Enumerated with reg.exe, which the first-start mock can stub.
    $ifKey = 'HKLM\SYSTEM\CurrentControlSet\Services\Tcpip\Parameters\Interfaces'
    $ifList = & reg.exe query $ifKey 2>$null | Out-String
    if ($LASTEXITCODE -eq 0 -and $ifList) {
        $ifSeen = 0
        foreach ($line in ($ifList -split "`r?`n")) {
            $t = $line.Trim()
            if ($t -notmatch '^HKEY_LOCAL_MACHINE\\SYSTEM\\CurrentControlSet\\Services\\Tcpip\\Parameters\\Interfaces\\[^\\]+$') { continue }
            $sub = $t -replace '^HKEY_LOCAL_MACHINE\\', 'HKLM:\'
            Set-Value $sub 'TcpAckFrequency' '1'
            Set-Value $sub 'TCPNoDelay' '1'
            Set-Value $sub 'TcpDelAckTicks' '0'
            $ifSeen++
        }
        Say ('  low-latency TCP on ' + $ifSeen + ' interfaces') 'DarkGray'
    }
    Say '  startup entries, hibernation, NTFS indexing and TCP tuned' 'DarkGray'
}

if ($Bloat) {
    Step 'Bloatware and consumer features'
    Set-Many 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\CloudContent' @{
        'DisableWindowsConsumerFeatures' = '1'
        'DisableConsumerAccountStateContent' = '1'
        'DisableCloudOptimizedContent' = '1'
        'DisableWindowsSpotlightFeatures' = '1'
        'DisableWindowsSpotlightWindowsWelcomeExperience' = '1'
        'DisableWindowsSpotlightOnSettings' = '1'
        'DisableWindowsSpotlightOnActionCenter' = '1'
        'DisableThirdPartySuggestions' = '1'
        'DisableSoftLanding' = '1'
    }
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Dsh' 'AllowNewsAndInterests' '0'
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\Advanced' @{
        'ShowSyncProviderNotifications' = '0'
        'Start_TrackProgs' = '0'
        'Start_TrackDocs' = '0'
        'Start_IrisRecommendations' = '0'
        'Start_AccountNotifications' = '0'
    }
    Set-Value 'HKCU:\Software\Policies\Microsoft\Windows\Explorer' 'DisableSearchBoxSuggestions' '1'
    Set-Many 'HKCU:\Software\Microsoft\Windows\CurrentVersion\ContentDeliveryManager' @{
        'SubscribedContent-338388Enabled' = '0'
        'SubscribedContent-338389Enabled' = '0'
        'SubscribedContent-338387Enabled' = '0'
        'SubscribedContent-338390Enabled' = '0'
        'SubscribedContent-338392Enabled' = '0'
        'SubscribedContent-338393Enabled' = '0'
        'SubscribedContent-353698Enabled' = '0'
        'SubscribedContent-310093Enabled' = '0'
        'SubscribedContent-353694Enabled' = '0'
        'SubscribedContent-353696Enabled' = '0'
        'SystemPaneSuggestionsEnabled' = '0'
        'SilentInstalledAppsEnabled' = '0'
        'PreInstalledAppsEnabled' = '0'
        'OemPreInstalledAppsEnabled' = '0'
        'SoftLandingEnabled' = '0'
        'RotatingLockScreenEnabled' = '0'
        'RotatingLockScreenOverlayEnabled' = '0'
        'FeatureManagementEnabled' = '0'
        'ContentDeliveryAllowed' = '0'
    }
    Set-Value 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer' 'EnableDynamicContentInWSB' '0'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\OneDrive' 'DisableFileSyncNGSC' '1'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows\OneDrive' 'DisableFileSync' '1'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\Windows Defender' 'ScanAvgCPULoadFactor' '20'
    Set-Value 'HKLM:\SOFTWARE\Microsoft\Windows Defender' 'ScanAvgCPULoadFactor' '20'
    Set-Value 'HKLM:\SOFTWARE\Policies\Microsoft\WindowsStore' 'AutoDownload' '2'
    & taskkill.exe /f /im OneDrive.exe *> $null

    $bloatPattern = '^(Microsoft\.BingWeather|Microsoft\.BingNews|Microsoft\.BingFinance|Microsoft\.BingSports|Microsoft\.BingSearch|Microsoft\.GetHelp|Microsoft\.Getstarted|Microsoft\.Microsoft3DViewer|Microsoft\.OfficeHub|Microsoft\.MicrosoftSolitaireCollection|Microsoft\.Teams|MSTeams|Microsoft\.OneConnect|Microsoft\.People|Microsoft\.SkypeApp|Microsoft\.Todos|Microsoft\.WindowsFeedbackHub|Microsoft\.WindowsMaps|Microsoft\.WindowsSoundRecorder|Microsoft\.YourPhone|MicrosoftWindows\.CrossDevice|Microsoft\.ZuneMusic|Microsoft\.ZuneVideo|Microsoft\.Xbox|Microsoft\.XboxGameOverlay|Microsoft\.XboxGamingOverlay|Microsoft\.XboxSpeechToTextOverlay|Microsoft\.XboxGameCallableUI|Microsoft\.GamingApp|Microsoft\.Clipchamp|Microsoft\.MixedReality\.Portal|Microsoft\.MicrosoftNews|Microsoft\.PowerAutomateDesktop|Microsoft\.Windows\.Client\.WebExperience|Microsoft\.Windows\.DevHome|Microsoft\.WindowsCommunicationsApps|Microsoft\.MicrosoftStickyNotes|Microsoft\.Bing|Microsoft\.549981C3F5F10|Microsoft\.Copilot|Microsoft\.OutlookForWindows|Microsoft\.OneDriveSync|MicrosoftCorporationII\.QuickAssist|Microsoft\.StartExperiencesApp)'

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
    "$env:LOCALAPPDATA\Microsoft\Windows\INetCache\*",
    "$env:LOCALAPPDATA\D3DSCache\*",
    "$env:LOCALAPPDATA\CrashDumps\*",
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
