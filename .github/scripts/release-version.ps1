<#
.SYNOPSIS
    Prints the version the installer gets, from gradle.properties (ADR 0018).
.DESCRIPTION
    With -Tag (a release), the tag must be "v" plus a plain x.y.z version, and gradle.properties
    must hold exactly that version, without -SNAPSHOT: a release is built from the version it says
    it is. Without -Tag (a test build), a -SNAPSHOT suffix is dropped, as the build does.
#>
param([string]$Tag = "", [string]$Properties = "gradle.properties")
$ErrorActionPreference = "Stop"

$line = Get-Content $Properties | Where-Object { $_ -match '^\s*version\s*=' } | Select-Object -First 1
if (-not $line) { throw "No version in $Properties." }
$version = ($line -split '=', 2)[1].Trim()

if ($Tag) {
    if ($Tag -notmatch '^v(\d+\.\d+\.\d+)$') {
        throw "The tag '$Tag' isn't a release tag: use v plus the version, for example v0.1.0."
    }
    if ($version -ne $Matches[1]) {
        throw "The tag '$Tag' doesn't match version=$version in $Properties. Set version=$($Matches[1]) there (without -SNAPSHOT) before tagging; see RELEASING.md."
    }
    Write-Output $version
} else {
    Write-Output ($version -replace '-SNAPSHOT$', '')
}
