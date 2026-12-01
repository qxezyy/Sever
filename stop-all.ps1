#requires -Version 5.1
[CmdletBinding()]
param()

Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$runFile = Join-Path $root '.windows-launcher-run-id'
$lockFile = Join-Path $root '.windows-launcher.lock'

try {
    if (-not (Test-Path -LiteralPath $runFile -PathType Leaf)) {
        Write-Host 'This copy is not running.'
        exit 0
    }
    $inactive = $false
    try {
        $probe = [IO.File]::Open($lockFile, [IO.FileMode]::OpenOrCreate,
            [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
        $probe.Dispose()
        $inactive = $true
    } catch [IO.IOException] { }
    if ($inactive) {
        Write-Host 'No active launcher. You can start the project with start-all.ps1.'
        exit 0
    }
    $runId = [IO.File]::ReadAllText($runFile).Trim()
    if (-not $runId) { throw 'The launcher is still starting. Try again in a moment.' }
    [IO.File]::WriteAllText((Join-Path $root '.windows-stop-request'), $runId,
        (New-Object System.Text.UTF8Encoding($false)))
    for ($attempt = 0; $attempt -lt 200; $attempt++) {
        if (-not (Test-Path -LiteralPath $runFile -PathType Leaf)) {
            Write-Host 'Stopped. Orders and trips are saved in local-data.'
            exit 0
        }
        if ([IO.File]::ReadAllText($runFile).Trim() -ne $runId) {
            Write-Host 'The previous run has stopped.'
            exit 0
        }
        Start-Sleep -Milliseconds 200
    }
    throw 'Stop request sent. Check the window running start-all.ps1.'
} catch {
    Write-Host ('ERROR: ' + $_.Exception.Message) -ForegroundColor Red
    exit 1
}
