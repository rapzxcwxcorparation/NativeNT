param(
    [string]$OfficeDir = (Join-Path $env:ProgramData 'ForHerNT\Office'),
    [switch]$DryRun
)

# Microsoft Office for ForHerNT: downloads Microsoft's Office Deployment Tool,
# unpacks it, installs Microsoft 365 Apps for enterprise with office.xml and
# turns on viewer mode. Run through "Install Office.bat" on the desktop.

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch { }

$Config = Join-Path $OfficeDir 'office.xml'
$DefaultConfig = Join-Path $OfficeDir 'office-default.xml'
$OdtExe = Join-Path $OfficeDir 'officedeploymenttool.exe'
$SetupExe = Join-Path $OfficeDir 'setup.exe'
$OdtUrl = 'https://download.microsoft.com/download/6c1eeb25-cf8b-41d9-8d0d-cc1dbc032140/officedeploymenttool_20527-20150.exe'
$OdtSha256 = '28BC762075C758B5EF841FE94487565168DEEED59F78DED5D5DFDFB08A9E827A'
$MinFree = 10GB
$OfficeApps = @(
    @{ File = 'WINWORD.EXE'; Name = 'Word' },
    @{ File = 'EXCEL.EXE'; Name = 'Excel' },
    @{ File = 'POWERPNT.EXE'; Name = 'PowerPoint' },
    @{ File = 'OUTLOOK.EXE'; Name = 'Outlook' },
    @{ File = 'ONENOTE.EXE'; Name = 'OneNote' },
    @{ File = 'MSACCESS.EXE'; Name = 'Access' },
    @{ File = 'MSPUB.EXE'; Name = 'Publisher' }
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

function Set-ViewerMode {
    try {
        & reg.exe add 'HKLM\SOFTWARE\Microsoft\Office\ClickToRun\Configuration' /v SharedComputerLicensing /t REG_SZ /d 1 /f 2>$null | Out-Null
        & reg.exe add 'HKLM\SOFTWARE\Policies\Microsoft\Office\16.0\Common\Licensing' /v ViewerMode /t REG_DWORD /d 1 /f 2>$null | Out-Null
    } catch {
        Say ('Could not set viewer mode: ' + $_.Exception.Message) 'DarkYellow'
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
}

Say 'ForHerNT - Microsoft Office installer' 'White'
Say 'Installs Microsoft 365 Apps for enterprise (Word, Excel and PowerPoint by default).'
Say 'Office runs in viewer mode: documents open to read and print.'

if (-not (Test-Path -LiteralPath $OfficeDir)) {
    New-Item -ItemType Directory -Path $OfficeDir -Force | Out-Null
}
if (-not (Test-Path -LiteralPath $Config)) {
    if (-not (Test-Path -LiteralPath $DefaultConfig)) { Fail 'The Office configuration is missing. Update or reinstall ForHerNT.' }
    Copy-Item -LiteralPath $DefaultConfig -Destination $Config
    Say ('Using the default settings: ' + $Config) 'DarkGray'
}

$root = Find-OfficeRoot
if ($DryRun) {
    Say ('Office folder: ' + $OfficeDir)
    Say ('Configuration: ' + $Config)
    if ($root) { Say ('Office is already installed in ' + $root) } else { Say 'Office is not installed yet.' }
    if (-not (Test-Path -LiteralPath (Join-Path $env:SystemRoot 'SysWOW64\ntdll.dll'))) { Say '32-bit program support is not installed.' 'Yellow' }
    exit 0
}

if ($root) {
    Set-ViewerMode
    Add-OfficeShortcuts $root
    Say ''
    Say ('Office is already installed: ' + $root) 'Green'
    Say 'Viewer mode is on and the Office shortcuts are on the Desktop and in Start.' 'Green'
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

Get-Odt
Expand-Odt

New-Item -ItemType Directory -Path (Join-Path $OfficeDir 'logs') -Force | Out-Null
Set-ViewerMode

Step 'Installing Office'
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
    Set-ViewerMode
    Add-OfficeShortcuts $root
    Say ''
    Say 'Microsoft Office is installed.' 'Green'
    Say 'Its programs open documents in viewer mode (read and print).' 'Green'
    Say 'Their shortcuts are on the Desktop and in Start.' 'Green'
    if ($code -ne 0) {
        Say ('Microsoft''s setup ended with code ' + $code + ' (often the licence check). The programs are installed.') 'DarkYellow'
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
