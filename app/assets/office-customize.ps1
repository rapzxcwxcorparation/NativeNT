param(
    [string]$OfficeDir = (Join-Path $env:ProgramData 'ForHerNT\Office')
)

# Microsoft Office customizer for ForHerNT: edits office.xml (apps, language,
# channel) for Install Office.bat. Run through "Customize Office.bat".

$ErrorActionPreference = 'Stop'

$Config = Join-Path $OfficeDir 'office.xml'
$DefaultConfig = Join-Path $OfficeDir 'office-default.xml'

$AppCatalog = @(
    @{ Id = 'Word'; Name = 'Word' },
    @{ Id = 'Excel'; Name = 'Excel' },
    @{ Id = 'PowerPoint'; Name = 'PowerPoint' },
    @{ Id = 'Outlook'; Name = 'Outlook' },
    @{ Id = 'OneNote'; Name = 'OneNote' },
    @{ Id = 'Access'; Name = 'Access' },
    @{ Id = 'Publisher'; Name = 'Publisher' }
)
$AlwaysExcluded = @('Groove', 'Lync', 'OutlookForWindows', 'OneDrive', 'Teams')
$Languages = @(
    @{ Id = 'en-us'; Name = 'English (United States)' },
    @{ Id = 'id-id'; Name = 'Bahasa Indonesia' },
    @{ Id = 'en-gb'; Name = 'English (United Kingdom)' },
    @{ Id = 'zh-cn'; Name = 'Chinese (Simplified)' },
    @{ Id = 'zh-tw'; Name = 'Chinese (Traditional)' },
    @{ Id = 'ja-jp'; Name = 'Japanese' },
    @{ Id = 'ko-kr'; Name = 'Korean' },
    @{ Id = 'de-de'; Name = 'German' },
    @{ Id = 'fr-fr'; Name = 'French' },
    @{ Id = 'es-es'; Name = 'Spanish' },
    @{ Id = 'pt-br'; Name = 'Portuguese (Brazil)' },
    @{ Id = 'ru-ru'; Name = 'Russian' },
    @{ Id = 'ar-sa'; Name = 'Arabic' },
    @{ Id = 'hi-in'; Name = 'Hindi' }
)
$Channels = @(
    @{ Id = 'Current'; Name = 'Current (monthly, recommended)' },
    @{ Id = 'MonthlyEnterprise'; Name = 'Monthly Enterprise' },
    @{ Id = 'SemiAnnual'; Name = 'Semi-Annual' },
    @{ Id = 'SemiAnnualPreview'; Name = 'Semi-Annual Preview' },
    @{ Id = 'BetaChannel'; Name = 'Beta Channel' }
)

$selectedApps = @('Word', 'Excel', 'PowerPoint')
$language = 'en-us'
$channel = 'Current'

function Say([string]$Text, [string]$Color = 'Gray') { Write-Host $Text -ForegroundColor $Color }

function Read-Settings {
    [xml]$xml = Get-Content -LiteralPath $Config -Raw -Encoding UTF8
    $add = @($xml.Configuration.Add)[0]
    if ($null -eq $add) { throw 'No Add element' }
    $product = @($add.Product)[0]
    if ($null -eq $product) { throw 'No Product element' }
    $script:channel = [string]$add.Channel
    if (-not $script:channel) { $script:channel = 'Current' }
    $langNode = @($product.Language)[0]
    if ($null -ne $langNode -and $langNode.ID) { $script:language = [string]$langNode.ID } else { $script:language = 'en-us' }
    $excluded = @()
    foreach ($e in @($product.ExcludeApp)) { if ($null -ne $e -and $e.ID) { $excluded += [string]$e.ID } }
    $picked = @()
    foreach ($app in $AppCatalog) { if ($excluded -notcontains $app.Id) { $picked += $app.Id } }
    if ($picked.Count -eq 0) { $picked = @('Word', 'Excel', 'PowerPoint') }
    $script:selectedApps = $picked
}

function Escape-Xml([string]$Text) { return [System.Security.SecurityElement]::Escape($Text) }

function Write-Settings {
    $lines = New-Object System.Collections.Generic.List[string]
    $lines.Add('<Configuration>')
    $lines.Add('  <Add OfficeClientEdition="64" Channel="' + (Escape-Xml $channel) + '">')
    $lines.Add('    <Product ID="O365ProPlusRetail">')
    $lines.Add('      <Language ID="' + (Escape-Xml $language) + '" />')
    foreach ($app in $AppCatalog) {
        if ($selectedApps -notcontains $app.Id) { $lines.Add('      <ExcludeApp ID="' + $app.Id + '" />') }
    }
    foreach ($id in $AlwaysExcluded) { $lines.Add('      <ExcludeApp ID="' + $id + '" />') }
    $lines.Add('    </Product>')
    $lines.Add('  </Add>')
    $lines.Add('  <Property Name="SharedComputerLicensing" Value="1" />')
    $lines.Add('  <Property Name="FORCEAPPSHUTDOWN" Value="TRUE" />')
    $lines.Add('  <Display Level="None" AcceptEULA="TRUE" />')
    $lines.Add('  <Logging Level="Standard" Path="' + (Escape-Xml (Join-Path $OfficeDir 'logs')) + '" />')
    $lines.Add('</Configuration>')
    $text = ($lines -join "`r`n") + "`r`n"
    [System.IO.File]::WriteAllText($Config, $text, (New-Object System.Text.UTF8Encoding($false)))
}

function App-Names {
    $names = @()
    foreach ($app in $AppCatalog) { if ($selectedApps -contains $app.Id) { $names += $app.Name } }
    if ($names.Count -eq 0) { return 'none' }
    return ($names -join ', ')
}

if (-not (Test-Path -LiteralPath $OfficeDir)) { New-Item -ItemType Directory -Path $OfficeDir -Force | Out-Null }
if (-not (Test-Path -LiteralPath $Config)) {
    if (Test-Path -LiteralPath $DefaultConfig) { Copy-Item -LiteralPath $DefaultConfig -Destination $Config }
    else { Write-Settings }
}
try { Read-Settings } catch {
    Say 'The saved Office settings could not be read; using the defaults.' 'Yellow'
    $selectedApps = @('Word', 'Excel', 'PowerPoint')
    $language = 'en-us'
    $channel = 'Current'
    Write-Settings
}

function Edit-Apps {
    while ($true) {
        Say ''
        Say 'Apps to install (type a number to toggle, 0 when done):' 'White'
        for ($i = 0; $i -lt $AppCatalog.Count; $i++) {
            $app = $AppCatalog[$i]
            $mark = if ($selectedApps -contains $app.Id) { '[x]' } else { '[ ]' }
            Say ('  ' + $mark + ' ' + ($i + 1) + '. ' + $app.Name)
        }
        $pick = Read-Host 'Number'
        if ($pick -eq '' -or $pick -eq '0') { break }
        if ($pick -notmatch '^[0-9]+$') { Say 'Choose a number from the list.' 'Yellow'; continue }
        $n = [int]$pick
        if ($n -lt 1 -or $n -gt $AppCatalog.Count) { Say 'Choose a number from the list.' 'Yellow'; continue }
        $id = $AppCatalog[$n - 1].Id
        if ($selectedApps -contains $id) {
            if ($selectedApps.Count -le 1) { Say 'Keep at least one app.' 'Yellow'; continue }
            $script:selectedApps = @($selectedApps | Where-Object { $_ -ne $id })
        } else {
            $script:selectedApps = @($selectedApps + $id)
        }
    }
    Write-Settings
    Say 'Apps saved.' 'Green'
}

function Edit-Language {
    while ($true) {
        Say ''
        Say 'Language of Office:' 'White'
        for ($i = 0; $i -lt $Languages.Count; $i++) {
            Say ('  ' + ($i + 1) + '. ' + $Languages[$i].Id + ' - ' + $Languages[$i].Name)
        }
        Say '  C. Other (type a language ID, for example nl-nl)'
        Say '  0. Back without changing'
        $pick = Read-Host 'Number or C'
        if ($pick -eq '' -or $pick -eq '0') { return }
        if ($pick -match '^[Cc]$') {
            $custom = Read-Host 'Language ID'
            if ($custom -match '^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})+$') {
                $script:language = $custom.ToLower()
                Write-Settings
                Say ('Language saved: ' + $language) 'Green'
                return
            }
            Say 'That does not look like a language ID, such as en-us or id-id.' 'Yellow'
            continue
        }
        if ($pick -notmatch '^[0-9]+$') { Say 'Choose a number from the list.' 'Yellow'; continue }
        $n = [int]$pick
        if ($n -lt 1 -or $n -gt $Languages.Count) { Say 'Choose a number from the list.' 'Yellow'; continue }
        $script:language = $Languages[$n - 1].Id
        Write-Settings
        Say ('Language saved: ' + $language) 'Green'
        return
    }
}

function Edit-Channel {
    while ($true) {
        Say ''
        Say 'Update channel:' 'White'
        for ($i = 0; $i -lt $Channels.Count; $i++) {
            Say ('  ' + ($i + 1) + '. ' + $Channels[$i].Name + ' (' + $Channels[$i].Id + ')')
        }
        Say '  0. Back without changing'
        $pick = Read-Host 'Number'
        if ($pick -eq '' -or $pick -eq '0') { return }
        if ($pick -notmatch '^[0-9]+$') { Say 'Choose a number from the list.' 'Yellow'; continue }
        $n = [int]$pick
        if ($n -lt 1 -or $n -gt $Channels.Count) { Say 'Choose a number from the list.' 'Yellow'; continue }
        $script:channel = $Channels[$n - 1].Id
        Write-Settings
        Say ('Channel saved: ' + $channel) 'Green'
        return
    }
}

function Restore-Defaults {
    if (Test-Path -LiteralPath $DefaultConfig) {
        Copy-Item -LiteralPath $DefaultConfig -Destination $Config -Force
    } else {
        $script:selectedApps = @('Word', 'Excel', 'PowerPoint')
        $script:language = 'en-us'
        $script:channel = 'Current'
        Write-Settings
    }
    Read-Settings
    Say 'Defaults restored.' 'Green'
}

while ($true) {
    Say ''
    Say 'ForHerNT - Microsoft Office Customizer' 'White'
    Say '----------------------------------------'
    Say '  Microsoft 365 Apps for enterprise, viewer mode (read and print).'
    Say ('  1. Apps       ' + (App-Names))
    Say ('  2. Language   ' + $language)
    Say ('  3. Channel    ' + $channel)
    Say '  4. Save and install now'
    Say '  5. Restore defaults'
    Say '  0. Exit'
    Say ''
    $choice = Read-Host 'Choose 0-5'
    switch ($choice) {
        '1' { Edit-Apps }
        '2' { Edit-Language }
        '3' { Edit-Channel }
        '4' {
            Write-Settings
            $installer = Join-Path $OfficeDir 'install.ps1'
            if (-not (Test-Path -LiteralPath $installer)) {
                Say 'install.ps1 is missing. Update or reinstall ForHerNT.' 'Red'
                exit 1
            }
            & $installer -OfficeDir $OfficeDir
            exit $LASTEXITCODE
        }
        '5' { Restore-Defaults }
        '0' { Say 'Nothing was installed.'; exit 0 }
        default { Say 'Choose 0-5.' 'Yellow' }
    }
}
