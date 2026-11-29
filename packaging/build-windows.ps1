<#
.SYNOPSIS
  Builds Aadukalam for Windows: an installer (.exe), a portable .zip that runs without
  installing, and a standalone server .zip. Nobody needs Java installed: each one carries a
  small Java runtime made with jlink (only the modules jdeps finds, no debug info, no man
  pages, compressed).

.EXAMPLE
  .\packaging\build-windows.ps1                 # everything, tests included
  .\packaging\build-windows.ps1 -SkipTests      # faster
  .\packaging\build-windows.ps1 -SkipInstaller  # only the zips (no WiX needed)

.NOTES
  Needs a JDK 21+ with jpackage (JAVA_HOME, or the newest JDK in C:\Program Files\Java).
  The installer needs WiX 3: taken from PATH, or downloaded once into packaging\.tools
  (official wixtoolset GitHub release, checked against a pinned SHA-256).
  Output: packaging\out\
#>
param(
    [switch]$SkipTests,
    [switch]$SkipInstaller,
    [switch]$SkipServer,
    [string]$JavaHome = $env:JAVA_HOME
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Pack = $PSScriptRoot
$Out = Join-Path $Pack 'out'
$Work = Join-Path $Out 'work'

$AppName = 'Aadukalam'
$ServerName = 'AadukalamServer'
$Vendor = 'Aadukalam'
$Description = 'Ludo with friends on your Wi-Fi, with voice chat'
$UpgradeUuid = '652893a5-a1b0-4028-afa8-5cc8126556f1'   # never change: lets new versions replace old ones
$WixUrl = 'https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip'
$WixSha256 = '6AC824E1642D6F7277D0ED7EA09411A508F6116BA6FAE0AA5F2C7DAA2FF43D31'

function Step($text) { Write-Host "`n== $text" -ForegroundColor Cyan }

function Invoke-Tool($exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$(Split-Path -Leaf $exe) failed with exit code $LASTEXITCODE" }
}

function Find-Jdk {
    if ($JavaHome -and (Test-Path (Join-Path $JavaHome 'bin\jpackage.exe'))) { return $JavaHome }
    $candidates = Get-ChildItem 'C:\Program Files\Java', 'C:\Program Files\Eclipse Adoptium' -Directory -ErrorAction SilentlyContinue |
        Where-Object { Test-Path (Join-Path $_.FullName 'bin\jpackage.exe') } |
        Sort-Object Name -Descending
    if ($candidates) { return $candidates[0].FullName }
    throw 'No JDK with jpackage found. Install JDK 21+ and set JAVA_HOME.'
}

function Get-AppVersion {
    [xml]$pom = Get-Content (Join-Path $Root 'pom.xml')
    $v = $pom.project.version -replace '-SNAPSHOT', ''
    if ($v -notmatch '^\d+\.\d+\.\d+$') { throw "jpackage needs a version like 1.2.3, the pom has '$($pom.project.version)'" }
    return $v
}

# smallest runtime that runs this jar: jdeps lists the modules, jlink builds just those
function New-Runtime($jar, $dest, [string[]]$extraModules) {
    $modules = (& "$Jdk\bin\jdeps.exe" --ignore-missing-deps --print-module-deps --multi-release 21 $jar).Trim()
    if ($LASTEXITCODE -ne 0 -or -not $modules) { throw "jdeps failed for $jar" }
    if ($extraModules) { $modules = (@($modules -split ',') + $extraModules | Select-Object -Unique) -join ',' }
    Write-Host "   modules: $modules"
    Invoke-Tool "$Jdk\bin\jlink.exe" @('--add-modules', $modules, '--strip-debug', '--no-header-files',
        '--no-man-pages', '--compress=zip-9', '--output', $dest)
}

function New-Zip($folder, $zip) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    if (Test-Path $zip) { Remove-Item $zip }
    [IO.Compression.ZipFile]::CreateFromDirectory($folder, $zip, [IO.Compression.CompressionLevel]::Optimal, $true)
}

function Use-Wix {
    if (Get-Command candle.exe -ErrorAction SilentlyContinue) { return }
    $tools = Join-Path $Pack '.tools'
    $wixDir = Join-Path $tools 'wix314'
    if (-not (Test-Path (Join-Path $wixDir 'candle.exe'))) {
        New-Item -ItemType Directory -Force $tools | Out-Null
        $zip = Join-Path $tools 'wix314-binaries.zip'
        if (-not (Test-Path $zip)) {
            Write-Host "   downloading WiX 3.14 from GitHub..."
            [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
            Invoke-WebRequest -UseBasicParsing -Uri $WixUrl -OutFile $zip
        }
        $hash = (Get-FileHash $zip -Algorithm SHA256).Hash
        if ($hash -ne $WixSha256) {
            Remove-Item $zip
            throw "WiX download has SHA-256 $hash, expected $WixSha256. Not using it."
        }
        Expand-Archive -Force $zip $wixDir
    }
    $env:PATH = "$wixDir;$env:PATH"
}

function Show-Size($file) {
    $mb = (Get-Item $file).Length / 1MB
    Write-Host ("   {0,-45} {1,7:N1} MB" -f (Split-Path -Leaf $file), $mb)
}

$Jdk = Find-Jdk
$Version = Get-AppVersion
Write-Host "JDK: $Jdk"
Write-Host "Version: $Version"

Step 'Maven build'
$mvnArgs = @('-B', 'clean', 'package')
if ($SkipTests) { $mvnArgs += '-DskipTests' }
Push-Location $Root
try { Invoke-Tool (Join-Path $Root 'mvnw.cmd') $mvnArgs } finally { Pop-Location }

if (Test-Path $Out) { Remove-Item -Recurse -Force $Out }
New-Item -ItemType Directory -Force $Work | Out-Null
$icon = Join-Path $Pack 'icons\aadukalam.ico'
$common = @('--app-version', $Version, '--vendor', $Vendor, '--icon', $icon, '--description', $Description)

Step 'Client runtime (jdeps + jlink)'
$clientInput = Join-Path $Work 'client-input'
New-Item -ItemType Directory -Force $clientInput | Out-Null
$clientJar = Get-ChildItem (Join-Path $Root 'client\target') -Filter 'client-*.jar' | Where-Object { $_.Name -notlike 'original-*' } | Select-Object -First 1
Copy-Item $clientJar.FullName (Join-Path $clientInput 'aadukalam.jar')
New-Runtime (Join-Path $clientInput 'aadukalam.jar') (Join-Path $Work 'client-runtime') @()

Step 'App image'
Invoke-Tool "$Jdk\bin\jpackage.exe" (@('--type', 'app-image', '--name', $AppName, '--dest', (Join-Path $Work 'image'),
    '--input', $clientInput, '--main-jar', 'aadukalam.jar', '--main-class', 'com.ludorooms.client.ChatClient',
    '--runtime-image', (Join-Path $Work 'client-runtime')) + $common)
$appImage = Join-Path $Work "image\$AppName"

Step 'Portable zip'
$portableZip = Join-Path $Out "$AppName-$Version-windows-portable.zip"
New-Zip $appImage $portableZip

if (-not $SkipInstaller) {
    Step 'Installer (.exe)'
    Use-Wix
    Invoke-Tool "$Jdk\bin\jpackage.exe" (@('--type', 'exe', '--name', $AppName, '--dest', $Out,
        '--app-image', $appImage, '--win-menu', '--win-menu-group', $AppName, '--win-shortcut',
        '--win-shortcut-prompt', '--win-dir-chooser', '--win-per-user-install',
        '--win-upgrade-uuid', $UpgradeUuid) + @('--app-version', $Version, '--vendor', $Vendor, '--description', $Description))
    $installer = Get-ChildItem $Out -Filter "$AppName-*.exe" | Select-Object -First 1
    Rename-Item $installer.FullName "$AppName-$Version-windows-setup.exe"
}

if (-not $SkipServer) {
    Step 'Standalone server zip'
    $serverInput = Join-Path $Work 'server-input'
    New-Item -ItemType Directory -Force $serverInput | Out-Null
    $serverJar = Get-ChildItem (Join-Path $Root 'server\target') -Filter 'server-*.jar' | Where-Object { $_.Name -notlike 'original-*' } | Select-Object -First 1
    Copy-Item $serverJar.FullName (Join-Path $serverInput 'aadukalam-server.jar')
    # the console launcher prints to cmd.exe, whose code page may need the extra charsets
    New-Runtime (Join-Path $serverInput 'aadukalam-server.jar') (Join-Path $Work 'server-runtime') @('jdk.charsets')
    Invoke-Tool "$Jdk\bin\jpackage.exe" (@('--type', 'app-image', '--name', $ServerName, '--dest', (Join-Path $Work 'server-image'),
        '--input', $serverInput, '--main-jar', 'aadukalam-server.jar', '--main-class', 'com.ludorooms.server.ChatServer',
        '--runtime-image', (Join-Path $Work 'server-runtime'),
        '--add-launcher', "$ServerName-Console=$(Join-Path $Pack 'jpackage\server-console.properties')") + $common)
    New-Zip (Join-Path $Work "server-image\$ServerName") (Join-Path $Out "$ServerName-$Version-windows.zip")
}

Step 'Done'
Get-ChildItem $Out -File | ForEach-Object { Show-Size $_.FullName }
