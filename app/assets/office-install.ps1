param(
    [string]$OfficeDir = (Join-Path $env:ProgramData 'ForHerNT\Office'),
    [switch]$DryRun,
    [switch]$NoActivate
)

# Microsoft Office LTSC 2021 Professional Plus for ForHerNT: downloads Microsoft's
# Office Deployment Tool, installs only Word, Excel and PowerPoint over the
# PerpetualVL2021 channel, then activates with the volume licence key through
# ospp.vbs. Run through "Install Office.bat" on the desktop.

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch { }

$Config = Join-Path $OfficeDir 'office.xml'
$DefaultConfig = Join-Path $OfficeDir 'office-default.xml'
$RemoveConfig = Join-Path $OfficeDir 'remove.xml'
$OdtExe = Join-Path $OfficeDir 'officedeploymenttool.exe'
$SetupExe = Join-Path $OfficeDir 'setup.exe'
$OdtUrl = 'https://download.microsoft.com/download/6c1eeb25-cf8b-41d9-8d0d-cc1dbc032140/officedeploymenttool_20527-20150.exe'
$OdtSha256 = '28BC762075C758B5EF841FE94487565168DEEED59F78DED5D5DFDFB08A9E827A'
$MinFree = 10GB
$ProductKey = 'FXYTK-NJJ8C-GB6DW-3DYQT-6F7TH'   # Office LTSC Professional Plus 2021, KMS client key
$KmsHosts = @(
    'kms.loli.beer',
    'kms.03k.org',
    'kms.lotro.cc',
    'kms.digiboy.ir',
    'kms8.msguides.com',
    'kms.digitalville.com',
    'kms.leaderwave.com',
    'kms.chinancce.com'
)
$OfficeApps = @(
    @{ File = 'WINWORD.EXE'; Name = 'Word' },
    @{ File = 'EXCEL.EXE'; Name = 'Excel' },
    @{ File = 'POWERPNT.EXE'; Name = 'PowerPoint' }
)

function Say([string]$Text, [string]$Color = 'Gray') { Write-Host $Text -ForegroundColor $Color }
function Step([string]$Text) { Say ''; Say ('==> ' + $Text) 'White' }
function Fail([string]$Text) { Say ''; Say ('ERROR: ' + $Text) 'Red'; exit 1 }

function Find-OfficeRoot {
    $candidates = @()
    if ($env:ProgramFiles) { $candidates += (Join-Path $env:ProgramFiles 'Microsoft Office\root\Office16') }
    if (${env:ProgramFiles(x86)}) { $candidates += (Join-Path ${env:ProgramFiles(x86)} 'Microsoft Office\root\Office16') }
    $candidates += 'C:\Program Files\Microsoft Office\root\Office16'
    $candidates += 'C:\Program Files (x86)\Microsoft Office\root\Office16'
    foreach ($dir in ($candidates | Select-Object -Unique)) {
        foreach ($app in $OfficeApps) {
            if (Test-Path -LiteralPath (Join-Path $dir $app.File)) { return $dir }
        }
    }
    return $null
}

function Get-OfficeProducts {
    try {
        $v = Get-ItemProperty -Path 'HKLM:\SOFTWARE\Microsoft\Office\ClickToRun\Configuration' -Name ProductReleaseIds -ErrorAction Stop
        return [string]$v.ProductReleaseIds
    } catch {
        return ''
    }
}

function Add-OfficeShortcuts([string]$Root) {
    try {
        $wsh = New-Object -ComObject WScript.Shell
        $folders = @([Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('Programs'))
        foreach ($folder in $folders) {
            if (-not $folder) { continue }
            if (-not (Test-Path -LiteralPath $folder)) { New-Item -ItemType Directory -Path $folder -Force | Out-Null }
            foreach ($app in $OfficeApps) {
                $exe = Join-Path $Root $app.File
                if (Test-Path -LiteralPath $exe) {
                    $lnk = $wsh.CreateShortcut((Join-Path $folder ($app.Name + '.lnk')))
                    $lnk.TargetPath = $exe
                    $lnk.WorkingDirectory = $Root
                    $lnk.Save()
                }
            }
        }
    } catch {
        Say ('Could not make the shortcuts: ' + $_.Exception.Message) 'DarkYellow'
    }
}

function Save-Url([string]$Url, [string]$To) {
    Remove-Item -LiteralPath $To -Force -ErrorAction SilentlyContinue
    $curl = Join-Path $env:SystemRoot 'System32\curl.exe'
    if (Test-Path -LiteralPath $curl) {
        $curlArgs = '-L --fail --silent --show-error --retry 3 --connect-timeout 30 --output "' + $To + '" "' + $Url + '"'
        try {
            $p = Start-Process -FilePath $curl -ArgumentList $curlArgs -Wait -PassThru -NoNewWindow
            if ($p.ExitCode -eq 0 -and (Test-Path -LiteralPath $To) -and ((Get-Item -LiteralPath $To).Length -gt 0)) { return $true }
        } catch { }
    }
    Remove-Item -LiteralPath $To -Force -ErrorAction SilentlyContinue
    try {
        Invoke-WebRequest -Uri $Url -OutFile $To -UseBasicParsing
        return ((Test-Path -LiteralPath $To) -and ((Get-Item -LiteralPath $To).Length -gt 0))
    } catch {
        return $false
    }
}

function Get-Odt {
    if (Test-Path -LiteralPath $OdtExe) {
        try {
            if ((Get-FileHash -LiteralPath $OdtExe -Algorithm SHA256).Hash -eq $OdtSha256) { return }
        } catch { }
    }
    Step 'Downloading the Office Deployment Tool from Microsoft'
    $part = $OdtExe + '.part'
    $ok = $false
    if (Save-Url $OdtUrl $part) {
        $hash = (Get-FileHash -LiteralPath $part -Algorithm SHA256).Hash
        if ($hash -eq $OdtSha256) {
            $ok = $true
        } else {
            Say 'The pinned download did not match its checksum. Looking for the current version on Microsoft''s download page.' 'DarkYellow'
            Remove-Item -LiteralPath $part -Force -ErrorAction SilentlyContinue
        }
    }
    if (-not $ok) {
        $url = $null
        try {
            $page = Invoke-WebRequest -Uri 'https://www.microsoft.com/en-us/download/details.aspx?id=49117' -UseBasicParsing
            $m = [regex]::Match([string]$page.Content, 'https://download\.microsoft\.com/download/[0-9a-fA-F\-]+/officedeploymenttool_[0-9\-]+\.exe')
            if ($m.Success) { $url = $m.Value }
        } catch { }
        if (-not $url) { Fail 'Could not download the Office Deployment Tool. Check the connection and try again.' }
        if (-not (Save-Url $url $part)) { Fail 'Could not download the Office Deployment Tool. Check the connection and try again.' }
        $stream = [System.IO.File]::OpenRead($part)
        try {
            $head = New-Object byte[] 2
            $read = $stream.Read($head, 0, 2)
        } finally {
            $stream.Close()
        }
        if ($read -lt 2 -or $head[0] -ne 0x4D -or $head[1] -ne 0x5A) {
            Remove-Item -LiteralPath $part -Force -ErrorAction SilentlyContinue
            Fail 'The downloaded Office Deployment Tool is not a program. Check the connection and try again.'
        }
    }
    Move-Item -LiteralPath $part -Destination $OdtExe -Force
}

function Expand-Odt {
    if (Test-Path -LiteralPath $SetupExe) { return }
    Step 'Unpacking the Office Deployment Tool'
    $arg = '/extract:"' + $OfficeDir + '" /quiet'
    $p = Start-Process -FilePath $OdtExe -ArgumentList $arg -PassThru -WindowStyle Hidden
    for ($i = 0; $i -lt 240 -and -not $p.HasExited; $i++) { Start-Sleep -Milliseconds 500 }
    if (-not $p.HasExited) {
        try { $p.Kill() } catch { }
    }
    for ($i = 0; $i -lt 60 -and -not (Test-Path -LiteralPath $SetupExe); $i++) { Start-Sleep -Milliseconds 500 }
    if (-not (Test-Path -LiteralPath $SetupExe)) {
        Fail 'The Office Deployment Tool did not unpack. Check that Windows can run 32-bit programs, then try again.'
    }
    Remove-Item -LiteralPath (Join-Path $OfficeDir 'configuration-Office365-x64.xml') -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath (Join-Path $OfficeDir 'configuration-Office365-x86.xml') -Force -ErrorAction SilentlyContinue
}

function Write-RemoveConfig {
    $remove = @'
<Configuration>
  <Remove All="TRUE" />
  <Display Level="None" AcceptEULA="TRUE" />
</Configuration>
'@
    Set-Content -LiteralPath $RemoveConfig -Value $remove -Encoding ASCII
}

function Remove-OtherOffice {
    Step 'Switching from the Office that is installed to Office LTSC 2021'
    Write-RemoveConfig
    try {
        $p = Start-Process -FilePath $SetupExe -ArgumentList ('/configure "' + $RemoveConfig + '"') -Wait -PassThru
        Say ('Removing the old Office ended with code ' + $p.ExitCode + '.') 'DarkGray'
    } catch {
        Fail ('Could not remove the old Office: ' + $_.Exception.Message)
    }
}

function Get-Ospp([string]$Root) {
    $cands = @()
    if ($Root) { $cands += (Join-Path $Root 'OSPP.VBS') }
    if ($env:ProgramFiles) { $cands += (Join-Path $env:ProgramFiles 'Microsoft Office\Office16\OSPP.VBS') }
    if (${env:ProgramFiles(x86)}) { $cands += (Join-Path ${env:ProgramFiles(x86)} 'Microsoft Office\Office16\OSPP.VBS') }
    foreach ($f in ($cands | Select-Object -Unique)) { if (Test-Path -LiteralPath $f) { return $f } }
    return $null
}

function Invoke-Ospp([string]$Script, [string[]]$More) {
    $cscript = Join-Path $env:SystemRoot 'System32\cscript.exe'
    if (-not (Test-Path -LiteralPath $cscript)) { $cscript = 'cscript.exe' }
    $all = @('//nologo', $Script) + $More
    try {
        return (& $cscript @all 2>&1 | Out-String)
    } catch {
        return ''
    }
}

function Test-Licensed([string]$Script) {
    $out = Invoke-Ospp $Script @('/dstatus')
    if (-not $out) { return $false }
    # A licensed product shows a status between dashes (---LICENSED---); failures name themselves.
    if ($out -match '(?i)UNLICENSED|NOTIFICATION|GRACE|ERROR|EXPIRED') { return $false }
    return ($out -match '---[^-]+---')
}

function Show-License([string]$Script) {
    $out = Invoke-Ospp $Script @('/dstatus')
    if (-not $out) { return }
    $lines = @($out -split "`r?`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ -and ($_ -match 'LICENSE|---|ERROR|PRODUCT KEY|SKU') })
    if ($lines.Count -eq 0) { $lines = @($out -split "`r?`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ } | Select-Object -First 8) }
    foreach ($line in ($lines | Select-Object -First 10)) { Say ('  ' + $line) 'DarkGray' }
}

function Activate-Office([string]$Root) {
    $ospp = Get-Ospp $Root
    if (-not $ospp) {
        Say 'OSPP.VBS was not found; activation was skipped.' 'Yellow'
        return $false
    }
    Step 'Activating Office LTSC 2021 Professional Plus'
    $null = Invoke-Ospp $ospp @('/inpkey:' + $ProductKey)
    $hosts = @()
    $custom = Join-Path $OfficeDir 'kms.txt'
    if (Test-Path -LiteralPath $custom) {
        try {
            $hosts += @(Get-Content -LiteralPath $custom | ForEach-Object { $_.Trim() } | Where-Object { $_ -and -not $_.StartsWith('#') })
        } catch { }
    }
    $hosts += $KmsHosts
    $hosts = @($hosts | Select-Object -Unique)
    foreach ($h in $hosts) {
        if ($h -notmatch '^[A-Za-z0-9.-]+(:[0-9]{1,5})?$') { continue }
        $null = Invoke-Ospp $ospp @('/sethst:' + $h)
        $null = Invoke-Ospp $ospp @('/setprt:1688')
        Say ('Trying the activation server ' + $h + ' ...') 'DarkGray'
        $null = Invoke-Ospp $ospp @('/act')
        if (Test-Licensed $ospp) {
            Say ('Office is activated through ' + $h + '.') 'Green'
            Show-License $ospp
            return $true
        }
    }
    Say 'Office is installed, but activation did not go through yet.' 'Yellow'
    Say 'Check the internet connection and run Install Office.bat again; it only repeats the activation.' 'Yellow'
    Show-License $ospp
    return $false
}

Say 'ForHerNT - Microsoft Office LTSC 2021 installer' 'White'
Say 'Installs Office LTSC 2021 Professional Plus: Word, Excel and PowerPoint only, then activates it.'
Say 'Needs about 10 GB free and the official Windows 11 image with the 32-bit add-on.'

if (-not (Test-Path -LiteralPath $OfficeDir)) {
    New-Item -ItemType Directory -Path $OfficeDir -Force | Out-Null
}
if (-not (Test-Path -LiteralPath $DefaultConfig)) { Fail 'The Office configuration is missing. Update or reinstall ForHerNT.' }
# The configuration is ours alone: always written fresh, so an old package choice cannot stay behind.
Copy-Item -LiteralPath $DefaultConfig -Destination $Config -Force
Say ('Office configuration: Office LTSC 2021 Professional Plus, Word, Excel, PowerPoint (' + $Config + ')') 'DarkGray'

$root = Find-OfficeRoot
$products = Get-OfficeProducts

if ($DryRun) {
    Say ('Office folder: ' + $OfficeDir)
    Say ('Configuration: ' + $Config)
    if ($root) { Say ('Office is already installed in ' + $root + ' [' + $products + ']') } else { Say 'Office is not installed yet.' }
    if (-not (Test-Path -LiteralPath (Join-Path $env:SystemRoot 'SysWOW64\ntdll.dll'))) { Say '32-bit program support is not installed.' 'Yellow' }
    $ospp = Get-Ospp $root
    if ($ospp) { Say ('OSPP: ' + $ospp) } else { Say 'OSPP.VBS not found.' 'Yellow' }
    Say ('Activation servers: ' + ($KmsHosts -join ', '))
    exit 0
}

if (-not (Test-Path -LiteralPath (Join-Path $env:SystemRoot 'SysWOW64\ntdll.dll'))) {
    Say ''
    Say '32-bit (x86) program support is not installed in this Windows yet.' 'Yellow'
    Say 'Microsoft''s Office Deployment Tool is a 32-bit program and needs it.' 'Yellow'
    Say 'On the official Windows 11 image, open the ForHerNT menu, choose "32-bit programs" and add it.' 'Yellow'
    Say 'Then run Install Office.bat again. Tiny11 does not include the 32-bit files.' 'Yellow'
    exit 2
}

$free = $null
try { $free = (Get-PSDrive -Name C).Free } catch { }
if ($null -ne $free -and $free -lt $MinFree) {
    $gb = [math]::Round($free / 1GB, 1)
    Say ''
    Say ('Only ' + $gb + ' GB free on C:. Office needs about 10 GB.') 'Yellow'
    $answer = Read-Host 'Continue anyway? [y/N]'
    if ($answer -notmatch '^[Yy]') { Say 'Stopped.'; exit 1 }
}

if ($root) {
    if ($products -match 'ProPlus2021Volume') {
        Add-OfficeShortcuts $root
        if (-not $NoActivate) { $null = Activate-Office $root }
        Say ''
        Say ('Office LTSC 2021 is already installed: ' + $root) 'Green'
        Say 'The Word, Excel and PowerPoint shortcuts are on the Desktop and in Start.' 'Green'
        exit 0
    }
    Get-Odt
    Expand-Odt
    Remove-OtherOffice
    $root = Find-OfficeRoot
    if ($root) {
        Say ''
        Say 'The old Office could not be removed automatically.' 'Red'
        Say 'Remove it in Settings > Apps, then run Install Office.bat again.' 'Yellow'
        exit 1
    }
    $products = ''
}

Get-Odt
Expand-Odt
New-Item -ItemType Directory -Path (Join-Path $OfficeDir 'logs') -Force | Out-Null

Step 'Installing Office LTSC 2021 Professional Plus'
Say 'Microsoft''s installer runs without a window. This can take about 20 minutes.'
Say 'Keep ForHerNT on the screen: Android stops the network when it is not.' 'Yellow'
try {
    $p = Start-Process -FilePath $SetupExe -ArgumentList ('/configure "' + $Config + '"') -Wait -PassThru
    $code = $p.ExitCode
} catch {
    Fail ('Could not start Microsoft''s Office setup: ' + $_.Exception.Message)
}

$root = Find-OfficeRoot
if ($root) {
    Add-OfficeShortcuts $root
    $activated = $false
    if (-not $NoActivate) { $activated = Activate-Office $root }
    Say ''
    Say 'Microsoft Office LTSC 2021 is installed: Word, Excel and PowerPoint.' 'Green'
    Say 'Their shortcuts are on the Desktop and in Start.' 'Green'
    if ($activated) { Say 'Office is activated.' 'Green' }
    elseif (-not $NoActivate) { Say 'Activation is still open; run Install Office.bat again when online.' 'Yellow' }
    if ($code -ne 0) {
        Say ('Microsoft''s setup ended with code ' + $code + '. The programs are installed.') 'DarkYellow'
    }
    exit 0
}

Say ''
Say ('Office was not installed (setup exit code ' + $code + ').') 'Red'
$logs = @()
try { $logs = @(Get-ChildItem -Path (Join-Path $OfficeDir 'logs') -Filter '*.log' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending) } catch { }
if ($logs.Count -eq 0) {
    try { $logs = @(Get-ChildItem -Path $env:TEMP -Filter 'OfficeSetup*.log' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending) } catch { }
}
if ($logs.Count -gt 0) { Say ('Log: ' + $logs[0].FullName) }
Say 'Check the connection and free space, then run Install Office.bat again.'
exit 1
