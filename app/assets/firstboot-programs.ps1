# Installs the Tiny11 programs ticked in the app, once, before the desktop first opens.
# Reads programs= from setup.ini; logs to ProgramData\NativeNT\programs.log and writes progress to programs.status.

param(
    [string]$Ini = '',
    [string]$Here = '',
    [string]$Log = ''
)

$ErrorActionPreference = 'SilentlyContinue'
if (-not $Here) { $Here = $PSScriptRoot }
if (-not $Here) { $Here = Split-Path -Parent $MyInvocation.MyCommand.Path }
if (-not $Ini) { $Ini = Join-Path $Here 'setup.ini' }
if (-not $Log) { $Log = Join-Path $Here 'programs.log' }

$root = ''
if ($env:ProgramData) { $root = Join-Path $env:ProgramData 'NativeNT' }
if (-not $root) { $root = Join-Path $Here '' }
$statusFile = Join-Path $root 'programs.status'
$script:failed = 0
$order = @()

function Note([string]$Text) {
    try { Add-Content -LiteralPath $Log -Value ('[programs] ' + (Get-Date -Format s) + ' ' + $Text) -ErrorAction SilentlyContinue } catch { }
    # Write-Host, not Write-Output: the pipeline is reserved for function return values.
    Write-Host ('[programs] ' + $Text)
}

# The loading screen in Android reads these lines. state=finished ends its wait; the other states carry the program step.
function Set-Status([string]$State, [string]$Program = '', [int]$Index = 0, [int]$Total = 0) {
    try {
        $lines = @('state=' + $State)
        if ($Program) { $lines += ('program=' + $Program) }
        if ($Total -gt 0) {
            $lines += ('index=' + $Index)
            $lines += ('total=' + $Total)
        }
        $lines += ('failed=' + $script:failed)
        $text = ($lines -join "`n") + "`n"
        $tmp = $statusFile + '.new'
        $enc = New-Object System.Text.UTF8Encoding($false)
        [IO.File]::WriteAllText($tmp, $text, $enc)
        if ([IO.File]::Exists($statusFile)) {
            try { [IO.File]::Replace($tmp, $statusFile, $null) }
            catch { [IO.File]::Copy($tmp, $statusFile, $true); [IO.File]::Delete($tmp) }
        } else {
            [IO.File]::Move($tmp, $statusFile)
        }
    } catch { }
}

try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch { }

$picked = ''
if (Test-Path -LiteralPath $Ini) {
    try {
        foreach ($line in (Get-Content -LiteralPath $Ini -ErrorAction Stop)) {
            $t = $line.Trim()
            if ($t -match '^programs\s*=\s*(.*)$') { $picked = $Matches[1].Trim() }
        }
    } catch { }
}
if (-not $picked) { Note 'nothing chosen'; exit 0 }
$want = @($picked.ToLowerInvariant().Split(',') | ForEach-Object { $_.Trim() } | Where-Object { $_ })

$work = Join-Path $root 'downloads'
$pf = if ($env:ProgramFiles) { $env:ProgramFiles } else { 'C:\Program Files' }
$pf86 = if (${env:ProgramFiles(x86)}) { ${env:ProgramFiles(x86)} } else { 'C:\Program Files (x86)' }
$sys = if ($env:SystemRoot) { $env:SystemRoot } else { 'C:\Windows' }

function Installed([string]$Id) {
    switch ($Id) {
        'libreoffice' {
            return ((Test-Path -LiteralPath (Join-Path $pf 'LibreOffice\program\soffice.exe')) -or
                    (Test-Path -LiteralPath (Join-Path $pf86 'LibreOffice\program\soffice.exe')))
        }
        '7zip' { return (Test-Path -LiteralPath (Join-Path $pf '7-Zip\7z.exe')) }
        'chrome' { return (Test-Path -LiteralPath (Join-Path $pf 'Google\Chrome\Application\chrome.exe')) }
        'vlc' { return (Test-Path -LiteralPath (Join-Path $pf 'VideoLAN\VLC\vlc.exe')) }
        'notepadpp' { return (Test-Path -LiteralPath (Join-Path $pf 'Notepad++\notepad++.exe')) }
        'everything' { return (Test-Path -LiteralPath (Join-Path $pf 'Everything\Everything.exe')) }
    }
    return $false
}

function Save-File([string]$Url, [string]$To) {
    try { Remove-Item -LiteralPath $To -Force -ErrorAction SilentlyContinue } catch { }
    $curl = Join-Path $sys 'System32\curl.exe'
    if (Test-Path -LiteralPath $curl) {
        $curlArgs = '-L --fail --silent --show-error --retry 3 --retry-delay 2 --connect-timeout 30 --output "' + $To + '" "' + $Url + '"'
        try {
            $p = Start-Process -FilePath $curl -ArgumentList $curlArgs -Wait -PassThru -NoNewWindow
            if ($p.ExitCode -eq 0 -and (Test-Path -LiteralPath $To) -and ((Get-Item -LiteralPath $To).Length -gt 0)) { return $true }
        } catch { }
    }
    try {
        Remove-Item -LiteralPath $To -Force -ErrorAction SilentlyContinue
        Invoke-WebRequest -Uri $Url -OutFile $To -UseBasicParsing
        return ((Test-Path -LiteralPath $To) -and ((Get-Item -LiteralPath $To).Length -gt 0))
    } catch { return $false }
}

function Shortcut([string]$Name, [string]$Exe, [string]$More = '') {
    $shell = Join-Path $sys 'System32\pntshell.exe'
    if (-not (Test-Path -LiteralPath $shell)) { return }
    try {
        if ($More) { & $shell shortcut $Name $Exe $More *> $null } else { & $shell shortcut $Name $Exe *> $null }
    } catch { }
}

function Get-Spec([string]$Id) {
    switch ($Id) {
        'libreoffice' { return @{ File = 'libreoffice.msi'; Url = 'https://download.documentfoundation.org/libreoffice/stable/26.8.4/win/aarch64/LibreOffice_26.8.4_Win_aarch64.msi'; Sha = '87def4bd1dd8ad78cd7db9e0e16e0ee0e0035232afbca424668279a959c1e1d0'; Kind = 'msi' } }
        'chrome' { return @{ File = 'chrome.msi'; Url = 'https://dl.google.com/dl/chrome/install/googlechromestandaloneenterprise_arm64.msi'; Sha = ''; Kind = 'cmd' } }
        '7zip' { return @{ File = '7zip.exe'; Url = 'https://www.7-zip.org/a/7z2606-arm64.exe'; Sha = '036a00d478ef81f4b4b85fb37b0f934d558341f3f51aa7d36d2a26454740e625'; Kind = 'cmd' } }
        'vlc' { return @{ File = 'vlc.7z'; Url = 'https://download.videolan.org/pub/videolan/vlc/3.0.24/winarm64/vlc-3.0.24-winarm64.7z'; Sha = '4c448ca4995bafc4954a4c929bc7dad756eb0a234afc9d58946ad05b8fe51389'; Kind = 'cmd' } }
        'notepadpp' { return @{ File = 'notepadpp.zip'; Url = 'https://github.com/notepad-plus-plus/notepad-plus-plus/releases/download/v8.9.9.1/npp.8.9.9.1.portable.arm64.zip'; Sha = 'de0c5d1f15ccbdeac05421e1c282cb3d7e2da97bac674efa576d8ace04a5f20b'; Kind = 'cmd' } }
        'everything' { return @{ File = 'everything.zip'; Url = 'https://www.voidtools.com/Everything-1.4.1.1032.ARM64.zip'; Sha = '23dca1a64574bf30c9988bbaf5f1d201a0ec7ee9a15e12270ae92a52183cccc8'; Kind = 'cmd' } }
    }
    return $null
}

function Install-One([string]$Id, [int]$Index, [int]$Total) {
    $spec = Get-Spec $Id
    if (-not $spec) { return $false }
    $to = Join-Path $work $spec.File
    Set-Status 'download' $Id $Index $Total
    Note ('downloading ' + $Id)
    if (-not (Save-File $spec.Url $to)) { Note ('download failed: ' + $Id); return $false }
    if ($spec.Sha) {
        Set-Status 'verify' $Id $Index $Total
        $got = ''
        try { $got = (Get-FileHash -LiteralPath $to -Algorithm SHA256).Hash.ToLowerInvariant() } catch { }
        if ($got -ne $spec.Sha.ToLowerInvariant()) {
            Note ('checksum mismatch: ' + $Id)
            Remove-Item -LiteralPath $to -Force -ErrorAction SilentlyContinue
            return $false
        }
    }
    Set-Status 'install' $Id $Index $Total
    if ($spec.Kind -eq 'msi') {
        Note 'installing LibreOffice silently'
        try {
            $arg = '/i "' + $to + '" /qn /norestart /l*v "' + (Join-Path $work 'libreoffice.log') + '"'
            $p = Start-Process -FilePath (Join-Path $sys 'System32\msiexec.exe') -ArgumentList $arg -Wait -PassThru
            Note ('msiexec exit ' + $p.ExitCode)
        } catch { Note ('msiexec failed: ' + $_.Exception.Message) }
        if (Installed 'libreoffice') {
            foreach ($dir in @((Join-Path $pf 'LibreOffice\program'), (Join-Path $pf86 'LibreOffice\program'))) {
                if (-not (Test-Path -LiteralPath (Join-Path $dir 'soffice.exe'))) { continue }
                Shortcut 'LibreOffice Writer' (Join-Path $dir 'swriter.exe')
                Shortcut 'LibreOffice Calc' (Join-Path $dir 'scalc.exe')
                Shortcut 'LibreOffice Impress' (Join-Path $dir 'simpress.exe')
                break
            }
            Remove-Item -LiteralPath $to -Force -ErrorAction SilentlyContinue
            return $true
        }
        return $false
    }
    $cmd = Join-Path $work 'get.cmd'
    if (Test-Path -LiteralPath $cmd) {
        $env:NATIVENT_NO_PAUSE = '1'
        try {
            $line = '/c "' + $cmd + '" ' + $Id
            $p = Start-Process -FilePath (Join-Path $sys 'System32\cmd.exe') -ArgumentList $line -Wait -PassThru -WindowStyle Hidden
            Note ('get.cmd ' + $Id + ' exit ' + $p.ExitCode)
        } catch { Note ('get.cmd failed: ' + $Id + ' ' + $_.Exception.Message) }
        Remove-Item -LiteralPath (Join-Path $work ($Id + '.done')) -Force -ErrorAction SilentlyContinue
    } else {
        Note 'get.cmd is missing'
    }
    if (Installed $Id) {
        Remove-Item -LiteralPath $to -Force -ErrorAction SilentlyContinue
        return $true
    }
    return $false
}

try {
    New-Item -ItemType Directory -Path $work -Force | Out-Null
    $source = Join-Path $Here 'get.cmd'
    if (Test-Path -LiteralPath $source) {
        try { Copy-Item -LiteralPath $source -Destination (Join-Path $work 'get.cmd') -Force } catch { }
    }
    # 7-Zip unpacks the other installers, so it always goes first when one of them is chosen.
    $cmdIds = @('chrome', 'vlc', 'notepadpp', 'everything')
    $needsZip = $false
    foreach ($id in $want) { if (($cmdIds -contains $id) -or ($id -eq '7zip')) { $needsZip = $true } }
    $order = @()
    if ($needsZip) { $order += '7zip' }
    foreach ($id in @('libreoffice', 'chrome', 'vlc', 'notepadpp', 'everything')) {
        if (($want -contains $id) -and ($order -notcontains $id)) { $order += $id }
    }
    Set-Status 'starting' '' 0 $order.Count
    $step = 0
    foreach ($id in $order) {
        $step++
        if (Installed $id) { Note ('already installed: ' + $id); continue }
        if (Install-One $id $step $order.Count) { Note ('installed: ' + $id) } else { $script:failed++; Note ('not installed: ' + $id) }
    }
} catch {
    Note ('failed: ' + $_.Exception.Message)
    $script:failed++
}
Set-Status 'finished' '' 0 $order.Count
if ($script:failed -gt 0) { exit 1 }
exit 0
