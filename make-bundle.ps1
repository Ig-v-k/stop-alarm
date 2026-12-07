<#
.SYNOPSIS
    Packs the whole repository (all branches) into one file to carry home.
    At home: git pull <path-to-bundle> main, then git push to GitHub.
.EXAMPLE
    .\make-bundle.ps1
    .\make-bundle.ps1 -Path D:\stop-alarm.bundle
#>
param(
    [string]$Path = (Join-Path (Split-Path $PSScriptRoot -Parent) 'stop-alarm.bundle')
)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

if (git status --porcelain) {
    Write-Warning "There are uncommitted changes; they will NOT be in the bundle."
}
git bundle create $Path --all
if ($LASTEXITCODE -ne 0) { throw "git bundle failed" }
git bundle verify $Path | Out-Null
Write-Host "Bundle: $Path ($(git rev-list --count HEAD) commits, last: $(git log -1 --format='%h %s'))"
