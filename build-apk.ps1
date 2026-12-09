<#
.SYNOPSIS
    Runs all tests and builds the APK into dist\. No Android Studio window needed.
.EXAMPLE
    .\build-apk.ps1
    .\build-apk.ps1 -SkipTests
#>
param(
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

# Gradle needs JDK 17+: take the one bundled with Android Studio unless JAVA_HOME already is new enough.
$studioJdk = Join-Path $env:LOCALAPPDATA 'Programs\Android Studio\jbr'
$javaHomeUsable = $env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe')) -and ($env:JAVA_HOME -notmatch '1\.8')
if (-not $javaHomeUsable) {
    if (-not (Test-Path $studioJdk)) { throw "JDK 17+ not found. Install Android Studio or set JAVA_HOME." }
    $env:JAVA_HOME = $studioJdk
}
if (-not $env:ANDROID_HOME) {
    $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}
if (-not (Test-Path $env:ANDROID_HOME)) { throw "Android SDK not found at $env:ANDROID_HOME" }

$tasks = @('checkDocs')
if (-not $SkipTests) { $tasks += 'test' }
$tasks += ':app-android:assembleRelease'

& .\gradlew.bat @tasks --console=plain
if ($LASTEXITCODE -ne 0) { throw "Build failed (exit code $LASTEXITCODE)" }

$commitCount = (git rev-list --count HEAD 2>$null)
if (-not $commitCount) { $commitCount = 1 }
New-Item -ItemType Directory -Force dist | Out-Null
$target = Join-Path $PSScriptRoot "dist\stop-alarm-$commitCount.apk"
Copy-Item 'app-android\build\outputs\apk\release\app-android-release.apk' $target -Force
Write-Host ""
Write-Host "APK: $target"
exit 0
