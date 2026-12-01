#requires -Version 5.1
[CmdletBinding()]
param([switch]$NoBrowser, [switch]$WithPostgres)

Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$utf8 = New-Object System.Text.UTF8Encoding($false)
$lock = $null
$runId = [Guid]::NewGuid().ToString('N')
$runFile = Join-Path $root '.windows-launcher-run-id'
$stopFile = Join-Path $root '.windows-stop-request'
$heartbeatFile = Join-Path $root ('.windows-heartbeat-' + $runId)
$children = New-Object 'System.Collections.Generic.List[object]'
$originalSecret = $env:DELIVERY_SESSION_SECRET
$ownsRun = $false
$result = 0

function Update-Heartbeat {
    [IO.File]::WriteAllText($heartbeatFile, [DateTime]::UtcNow.Ticks.ToString(), $utf8)
}

function Test-StopRequested {
    try {
        return (Test-Path -LiteralPath $stopFile -PathType Leaf) -and
            ([IO.File]::ReadAllText($stopFile).Trim() -eq $runId)
    } catch { return $false }
}

function Assert-NotStopping {
    if (Test-StopRequested) {
        throw (New-Object System.OperationCanceledException('Stop requested.'))
    }
}

function Test-PortInUse([int]$port) {
    $client = New-Object Net.Sockets.TcpClient
    try {
        $pending = $client.ConnectAsync('127.0.0.1', $port)
        return $pending.Wait(500) -and $client.Connected
    } catch { return $false }
    finally { $client.Dispose() }
}

function Get-LocalResponse([string]$url) {
    $response = $null
    $reader = $null
    try {
        $request = [Net.HttpWebRequest]::Create($url)
        $request.Proxy = $null
        $request.Timeout = 3000
        $request.ReadWriteTimeout = 3000
        try { $response = $request.GetResponse() }
        catch [Net.WebException] {
            if ($null -eq $_.Exception.Response) { return $null }
            $response = $_.Exception.Response
        }
        $reader = New-Object IO.StreamReader($response.GetResponseStream())
        return [pscustomobject]@{ Status = [int]$response.StatusCode; Body = $reader.ReadToEnd() }
    } catch { return $null }
    finally {
        if ($null -ne $reader) { $reader.Dispose() }
        if ($null -ne $response) { $response.Dispose() }
    }
}

function Test-Healthy([string]$url) {
    $answer = Get-LocalResponse $url
    if ($null -eq $answer -or $answer.Status -ne 200) { return $false }
    try { return ($answer.Body | ConvertFrom-Json).status -eq 'UP' }
    catch { return $false }
}

function Show-ServiceLog([string]$name) {
    foreach ($suffix in @('.log', '.error.log')) {
        $file = Join-Path $root ('logs/' + $name + $suffix)
        if (Test-Path -LiteralPath $file) {
            Write-Host ('--- logs/' + $name + $suffix + ' ---')
            Get-Content -LiteralPath $file -Tail 25 -Encoding UTF8 | ForEach-Object { Write-Host $_ }
        }
    }
}

function Start-ServiceProcess([string]$name, [int]$port) {
    Assert-NotStopping
    Write-Host ('Starting ' + $name + '...')
    Update-Heartbeat
    $arguments = '-Xms48m -Xmx256m -Dfile.encoding=UTF-8 -Dspring.config.additional-location=optional:file:./settings.properties -javaagent:"{0}" -Ddelivery.launcher.stopFile="{1}" -Ddelivery.launcher.runId={2} -Ddelivery.launcher.heartbeat="{3}" -jar "{4}"' -f `
        (Join-Path $root 'run/launcher-agent.jar'), $stopFile, $runId, $heartbeatFile, (Join-Path $root ('run/' + $name + '.jar'))
    $process = Start-Process -FilePath $java -ArgumentList $arguments -WorkingDirectory $root `
        -NoNewWindow -PassThru -RedirectStandardOutput (Join-Path $root ('logs/' + $name + '.log')) `
        -RedirectStandardError (Join-Path $root ('logs/' + $name + '.error.log'))
    $children.Add([pscustomobject]@{ Name = $name; Process = $process })
    $rows = @($children | ForEach-Object { [pscustomobject]@{ Name = $_.Name; Pid = $_.Process.Id } })
    [IO.File]::WriteAllText((Join-Path $root 'logs/windows-run.json'),
        ([pscustomobject]@{ RunId = $runId; LauncherPid = $PID; Services = $rows } | ConvertTo-Json -Depth 4), $utf8)
    for ($attempt = 0; $attempt -lt 120; $attempt++) {
        Update-Heartbeat
        Assert-NotStopping
        if ($process.HasExited) {
            Show-ServiceLog $name
            throw ($name + ' exited. Check its log in the logs folder.')
        }
        if (Test-Healthy ('http://127.0.0.1:' + $port + '/actuator/health')) {
            Write-Host ($name + ': OK')
            return
        }
        Start-Sleep -Milliseconds 1000
    }
    Show-ServiceLog $name
    throw ($name + ' did not become healthy within the startup timeout.')
}

try {
    foreach ($directory in @('logs', 'local-data')) {
        [void][IO.Directory]::CreateDirectory((Join-Path $root $directory))
    }
    try {
        $lock = [IO.File]::Open((Join-Path $root '.windows-launcher.lock'),
            [IO.FileMode]::OpenOrCreate, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
    } catch { throw 'This copy is already running. Use stop-all.ps1 before starting it again.' }

    $java = $null
    if ($env:JAVA_HOME) {
        $candidate = Join-Path $env:JAVA_HOME 'bin/java.exe'
        if (Test-Path -LiteralPath $candidate -PathType Leaf) { $java = $candidate }
    }
    if (-not $java) {
        $command = Get-Command java -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($null -ne $command) { $java = $command.Source }
    }
    if (-not $java) { throw 'Java not found. Install JDK 17 or 21, enable PATH, then reopen this launcher.' }
    $probe = New-Object Diagnostics.Process
    try {
        $probe.StartInfo.FileName = $java
        $probe.StartInfo.Arguments = '-version'
        $probe.StartInfo.UseShellExecute = $false
        $probe.StartInfo.CreateNoWindow = $true
        $probe.StartInfo.RedirectStandardError = $true
        $probe.StartInfo.RedirectStandardOutput = $true
        [void]$probe.Start()
        $version = $probe.StandardError.ReadToEnd() + $probe.StandardOutput.ReadToEnd()
        $probe.WaitForExit()
        if ($probe.ExitCode -ne 0 -or $version -notmatch 'version\s+"(?:1\.)?(\d+)') {
            throw 'Cannot read the Java version. Check JAVA_HOME and PATH.'
        }
        if ([int]$Matches[1] -lt 17) { throw 'Java 17+ is required. Update JAVA_HOME or PATH.' }
        Write-Host ('Java ' + $Matches[1] + ': ' + $java)
    } finally { $probe.Dispose() }

    $services = @(
        @{ Name = 'config-server'; Port = 8888 },
        @{ Name = 'discovery-server'; Port = 8761 },
        @{ Name = 'user-service'; Port = 8081 },
        @{ Name = 'courier-service'; Port = 8083 },
        @{ Name = 'delivery-service'; Port = 8082 },
        @{ Name = 'api-gateway'; Port = 8080 }
    )
    foreach ($service in $services) {
        if (-not (Test-Path -LiteralPath (Join-Path $root ('run/' + $service.Name + '.jar')) -PathType Leaf)) {
            throw ('Missing run/' + $service.Name + '.jar. Extract the complete archive first.')
        }
        if (Test-PortInUse $service.Port) { throw ('Port ' + $service.Port + ' is busy. Stop the previous copy or the app using it.') }
    }

    if ($WithPostgres) {
        $docker = Get-Command docker -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($null -eq $docker) { throw 'Docker not found. Install Docker Desktop: https://docs.docker.com/get-docker/' }
        if (-not (Test-Path -LiteralPath (Join-Path $root 'docker-compose.yml') -PathType Leaf)) {
            throw 'docker-compose.yml not found in project root.'
        }
        Write-Host 'Starting PostgreSQL container...'
        # Native tools (docker, pg_isready) write to stderr; in PowerShell 5.1
        # that would trip $ErrorActionPreference='Stop'. Temporarily relax it.
        $prevEa = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        try {
            & $docker.Source compose up -d postgres 2>&1 | ForEach-Object { Write-Host $_ }
            if ($LASTEXITCODE -ne 0) { throw 'docker compose up failed.' }
            $pgReady = $false
            for ($attempt = 0; $attempt -lt 30; $attempt++) {
                $null = & $docker.Source compose exec -T postgres pg_isready -U sever -d sever_admin 2>&1
                if ($LASTEXITCODE -eq 0) { $pgReady = $true; break }
                Start-Sleep -Seconds 1
            }
            if (-not $pgReady) { throw 'PostgreSQL did not become ready in 30s. Check: docker compose logs postgres' }
            Write-Host 'PostgreSQL ready on port 5433.'
        } finally {
            $ErrorActionPreference = $prevEa
        }
    }

    if (-not (Test-Path -LiteralPath (Join-Path $root 'run/launcher-agent.jar') -PathType Leaf)) {
        throw 'Missing run/launcher-agent.jar. Extract the complete archive first.'
    }
    $secretFile = Join-Path $root '.session-secret'
    if (-not (Test-Path -LiteralPath $secretFile -PathType Leaf)) {
        $bytes = New-Object byte[] 48
        $random = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $random.GetBytes($bytes) } finally { $random.Dispose() }
        [IO.File]::WriteAllText($secretFile, [Convert]::ToBase64String($bytes), $utf8)
    }
    if (-not $env:DELIVERY_SESSION_SECRET) {
        $env:DELIVERY_SESSION_SECRET = [IO.File]::ReadAllText($secretFile).Trim()
    }
    if ([string]::IsNullOrWhiteSpace($env:DELIVERY_SESSION_SECRET)) { throw 'The .session-secret file is empty.' }
    if (Test-Path -LiteralPath $stopFile) { Remove-Item -LiteralPath $stopFile -Force }
    [IO.File]::WriteAllText($runFile, $runId, $utf8)
    Update-Heartbeat
    $ownsRun = $true
    foreach ($service in $services) { Start-ServiceProcess $service.Name $service.Port }

    $gatewayReady = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        Update-Heartbeat
        Assert-NotStopping
        $deliveries = Get-LocalResponse 'http://127.0.0.1:8080/deliveries/api/geo/demo-addresses'
        $couriers = Get-LocalResponse 'http://127.0.0.1:8080/couriers/api/couriers/me'
        if ($null -ne $deliveries -and $deliveries.Status -eq 200 -and
            $null -ne $couriers -and $couriers.Status -eq 401) {
            $gatewayReady = $true
            break
        }
        Start-Sleep -Milliseconds 1000
    }
    if (-not $gatewayReady) { throw 'Gateway routes are not ready. Check logs/api-gateway.log.' }
    foreach ($port in @(8081, 8082, 8083)) {
        if (-not (Test-Healthy ('http://127.0.0.1:' + $port + '/actuator/health/db'))) {
            throw ('Database health check failed on port ' + $port)
        }
    }
    Write-Host ''
    Write-Host 'READY: http://localhost:8080' -ForegroundColor Green
    Write-Host 'Keep this window open. Stop: double-click stop-all.ps1 or press Ctrl+C here.'
    Write-Host 'The website and API use Gateway. Vue does not need a separate command.'
    if (-not $NoBrowser) {
        try { Start-Process 'http://localhost:8080' | Out-Null }
        catch { Write-Host 'Open http://localhost:8080 in your browser.' }
    }
    $reported = @{}
    while (-not (Test-StopRequested)) {
        Update-Heartbeat
        $alive = 0
        foreach ($child in $children) {
            if (-not $child.Process.HasExited) { $alive++; continue }
            if (-not $reported.ContainsKey($child.Name)) {
                $reported[$child.Name] = $true
                Write-Host ($child.Name + ' is unavailable. Other services remain running. See logs/' + $child.Name + '.log')
            }
        }
        if ($alive -eq 0) { throw 'All services have exited. Check the logs folder.' }
        Start-Sleep -Milliseconds 1000
    }
} catch [System.OperationCanceledException] {
    $result = 0
} catch {
    Write-Host ('ERROR: ' + $_.Exception.Message) -ForegroundColor Red
    $result = 1
} finally {
    if ($ownsRun) {
        Write-Host 'Stopping services and saving data...'
        [IO.File]::WriteAllText($stopFile, $runId, $utf8)
        $deadline = [DateTime]::UtcNow.AddSeconds(25)
        do {
            $remaining = @($children | Where-Object { -not $_.Process.HasExited })
            if ($remaining.Count -eq 0) { break }
            Start-Sleep -Milliseconds 200
        } while ([DateTime]::UtcNow -lt $deadline)
        foreach ($child in $children) {
            try {
                if (-not $child.Process.HasExited) {
                    Write-Host ('Forcing stop after timeout: ' + $child.Name)
                    $child.Process.Kill()
                }
                [void]$child.Process.WaitForExit(5000)
            } catch { Write-Host ('Check process ' + $child.Process.Id + ': ' + $_.Exception.Message) }
            finally { $child.Process.Dispose() }
        }
        foreach ($file in @($runFile, $stopFile, $heartbeatFile)) {
            if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file -Force }
        }
        Write-Host 'Stopped. Orders and trips are stored in local-data.'
    }
    $env:DELIVERY_SESSION_SECRET = $originalSecret
    if ($null -ne $lock) { $lock.Dispose() }
}
exit $result