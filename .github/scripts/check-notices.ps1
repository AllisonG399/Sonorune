<#
.SYNOPSIS
    Fails if the committed THIRD-PARTY-NOTICES.md is out of date (ADR 0018).
.DESCRIPTION
    Run after the build has regenerated the file (./gradlew :app:thirdPartyNotices, which
    jpackageMsi runs). Compares it with the committed copy, line by line. The two lines naming the
    exact Java runtime version are left out: the runtime comes from the build machine's JDK, and the
    installer always ships the file generated with it.
#>
param([string]$File = "THIRD-PARTY-NOTICES.md")
$ErrorActionPreference = "Stop"
# git's output is UTF-8; without this, Windows PowerShell reads it in the console's code page.
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)

function Get-Comparable([string[]]$lines) {
    $lines | Where-Object {
        $_ -notmatch '^\| Java runtime \(' -and $_ -notmatch '^Sonorune ships its own Java runtime'
    }
}

$committed = git show "HEAD:$File"
if ($LASTEXITCODE -ne 0) { throw "$File isn't committed." }
$generated = Get-Content $File -Encoding UTF8
$differences = Compare-Object (Get-Comparable $committed) (Get-Comparable $generated) -SyncWindow 0
if ($differences) {
    $differences | Select-Object -First 20 | ForEach-Object {
        $side = if ($_.SideIndicator -eq '<=') { 'committed' } else { 'generated' }
        Write-Output "  ${side}: $($_.InputObject)"
    }
    throw "$File is out of date: a library changed. Run ./gradlew :app:thirdPartyNotices and commit the file."
}
Write-Output "$File is up to date."
