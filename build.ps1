#requires -Version 5.1
[CmdletBinding()]
param()
Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'
$lock = $null
function Find-Tool([string[]]$names) {
    foreach ($name in $names) {
        $command = Get-Command $name -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($null -ne $command) { return $command.Source }
    }
    throw ('Build tool not found: ' + $names[0] + '. Read the source-build section in README.md.')
}
try {
    Set-Location -LiteralPath $PSScriptRoot
    try { $lock = [IO.File]::Open((Join-Path $PSScriptRoot '.windows-launcher.lock'),
        [IO.FileMode]::OpenOrCreate,[IO.FileAccess]::ReadWrite,[IO.FileShare]::None) }
    catch { throw 'Stop the project with stop-all.ps1 before rebuilding it.' }
    $npm = Find-Tool @('npm.cmd','npm')
    $maven = Find-Tool @('mvn.cmd','mvn')
    $python = Find-Tool @('py.exe','python.exe','python3','python')
    $pythonArgs = @()
    if ([IO.Path]::GetFileName($python) -eq 'py.exe') { $pythonArgs = @('-3') }
    Push-Location -LiteralPath (Join-Path $PSScriptRoot 'frontend-vue')
    try {
        & $npm ci --no-audit --no-fund
        if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' }
        & $npm run build
        if ($LASTEXITCODE -ne 0) { throw 'Vue build failed.' }
    } finally { Pop-Location }
    $static = Join-Path $PSScriptRoot 'api-gateway/src/main/resources/static'
    if (Test-Path -LiteralPath $static) { Remove-Item -LiteralPath $static -Recurse -Force }
    [void][IO.Directory]::CreateDirectory($static)
    Copy-Item -Path (Join-Path $PSScriptRoot 'frontend-vue/dist/*') -Destination $static -Recurse
    & $maven -B -ntp clean package
    if ($LASTEXITCODE -ne 0) { throw 'Maven build or tests failed. JDK 17+ is required.' }
    & $python @pythonArgs (Join-Path $PSScriptRoot 'package-runtime.py')
    if ($LASTEXITCODE -ne 0) { throw 'Runtime packaging failed.' }
    Write-Host 'Build complete. Run start-all.ps1.' -ForegroundColor Green
} catch {
    Write-Host ('ERROR: ' + $_.Exception.Message) -ForegroundColor Red
    exit 1
} finally { if ($null -ne $lock) { $lock.Dispose() } }
