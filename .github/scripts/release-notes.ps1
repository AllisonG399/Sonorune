<#
.SYNOPSIS
    Writes the release notes: the version's CHANGELOG summary, then how to install.
#>
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [Parameter(Mandatory = $true)][string]$Sha256,
    [Parameter(Mandatory = $true)][string]$Out,
    [string]$Changelog = "CHANGELOG.md",
    [string]$Repository = "AllisonG399/Sonorune"
)
$ErrorActionPreference = "Stop"

$section = New-Object System.Collections.Generic.List[string]
$inside = $false
foreach ($line in Get-Content $Changelog -Encoding UTF8) {
    if ($line -match '^## \[') {
        if ($inside) { break }
        $inside = $line -match ('^## \[' + [regex]::Escape($Version) + '\]')
        continue
    }
    if ($inside) { $section.Add($line) }
}
$text = ($section -join "`n").Trim()
if (-not $text) {
    throw "CHANGELOG.md has no section '## [$Version]'. Add it before tagging; see RELEASING.md."
}
# The summary for users comes before the section's first "###" heading; the detailed list after it
# stays in the changelog. Without a summary, the whole section is used.
$summary = ($text -split '(?m)^### ', 2)[0].Trim()
if ($summary) {
    $text = $summary + "`n`nThe full list of changes is in the [changelog](https://github.com/" +
        $Repository + "/blob/v$Version/CHANGELOG.md)."
}

$msi = "Sonorune-$Version.msi"
$notes = @"
$text

## Install

Download **$msi** below and open it. It installs Sonorune for all users in ``C:\Program Files\Sonorune``; Windows asks for permission once. Your listening history stays in ``%LOCALAPPDATA%\Sonorune`` and is never touched by installing, updating, or uninstalling.

The installer isn't code-signed yet, so Windows may show "Windows protected your PC" or "Unknown publisher". Choose **More info**, then **Run anyway**. You can check the download first: its SHA-256 is

``````
$Sha256  $msi
``````

(in PowerShell: ``Get-FileHash $msi``). The README has the full setup, including Web Scrobbler.
"@
[System.IO.File]::WriteAllText($Out, $notes.Replace("`r`n", "`n") + "`n", (New-Object System.Text.UTF8Encoding($false)))
Write-Output "Wrote $Out"
