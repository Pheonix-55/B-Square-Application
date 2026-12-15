param(
    [int]$Port = 4800,
    [switch]$Lan,
    [switch]$Silent
)

$ErrorActionPreference = "Stop"
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$NodeServer = Join-Path $ScriptDir "server.mjs"
$PsServer = Join-Path $ScriptDir "BSquare-Server.ps1"
$UpdaterScript = Join-Path $ScriptDir "Update-BSquare-Windows.ps1"
$Url = "http://localhost:$Port"

# Seamless Auto-Update on Launch (if manifestUrl is configured and autoUpdate is enabled)
if (Test-Path $UpdaterScript) {
    try {
        & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $UpdaterScript -AutoOnLaunch -NoRelaunch -Silent -Port $Port | Out-Null
    } catch {
        # Never block offline startup if update check cannot reach the internet
    }
}

function Open-BSquareWindow([string]$TargetUrl) {
    $EdgePath = @(
        "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe",
        "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe"
    ) | Where-Object { Test-Path $_ } | Select-Object -First 1

    $ChromePath = @(
        "$env:ProgramFiles\Google\Chrome\Application\chrome.exe",
        "${env:ProgramFiles(x86)}\Google\Chrome\Application\chrome.exe",
        "$env:LocalAppData\Google\Chrome\Application\chrome.exe"
    ) | Where-Object { Test-Path $_ } | Select-Object -First 1

    if ($EdgePath) {
        Start-Process -FilePath $EdgePath -ArgumentList "--app=$TargetUrl", "--window-size=1320,860"
    } elseif ($ChromePath) {
        Start-Process -FilePath $ChromePath -ArgumentList "--app=$TargetUrl", "--window-size=1320,860"
    } else {
        Start-Process $TargetUrl
    }
}

function Stop-StaleBSquareServer([int]$TargetPort) {
    $pidFile = Join-Path $ScriptDir "server.pid"
    if (Test-Path $pidFile) {
        try {
            $savedPid = [int](Get-Content -Path $pidFile -Raw -ErrorAction SilentlyContinue).Trim()
            if ($savedPid -gt 0 -and $savedPid -ne $PID) {
                $p = Get-Process -Id $savedPid -ErrorAction SilentlyContinue
                if ($p -and ($p.ProcessName -in @("node", "powershell", "pwsh"))) {
                    Stop-Process -Id $savedPid -Force -ErrorAction SilentlyContinue
                }
            }
        } catch {}
    }
    try {
        $procs = Get-CimInstance Win32_Process -ErrorAction SilentlyContinue
        if (-not $procs) { $procs = Get-WmiObject Win32_Process -ErrorAction SilentlyContinue }
        foreach ($p in $procs) {
            if (-not $p.ProcessId -or $p.ProcessId -eq $PID) { continue }
            $cmd = [string]$p.CommandLine
            if (-not $cmd) { continue }
            if (($cmd -match 'BSquare-Server\.ps1') -or (($p.Name -match '^node') -and ($cmd -match 'server\.mjs') -and ($cmd -match 'BSquareBilling|windows-companion|BSquare-Windows-App'))) {
                Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue
            }
        }
    } catch {}
    for ($w = 0; $w -lt 12; $w++) {
        try {
            $null = Invoke-RestMethod -Uri "http://localhost:$TargetPort/api/health" -TimeoutSec 1 -ErrorAction Stop
            Start-Sleep -Milliseconds 250
        } catch {
            break
        }
    }
}

$DiskVersionCode = 0
$VersionJsonPath = Join-Path $ScriptDir "version.json"
if (Test-Path $VersionJsonPath) {
    try {
        $DiskVersionCode = [int](Get-Content -Path $VersionJsonPath -Raw -Encoding UTF8 | ConvertFrom-Json).versionCode
    } catch {}
}

# If already running on this port AND matching the latest installed version/capabilities, open desktop window immediately
$AlreadyUp = $false
try {
    $Health = Invoke-RestMethod -Uri "$Url/api/health" -TimeoutSec 1
    if ($Health.status -eq "ok") {
        $RunningCode = if ($Health.versionCode) { [int]$Health.versionCode } else { 0 }
        $HasZipCap = [bool]$Health.supportsZipUpload
        if ($HasZipCap -and ($RunningCode -ge $DiskVersionCode)) {
            $AlreadyUp = $true
        } else {
            # Running server is an older build in memory — stop it and start the upgraded engine
            Stop-StaleBSquareServer $Port
        }
    }
} catch {}

if ($AlreadyUp) {
    Open-BSquareWindow $Url
    exit 0
}

$HasNode = [bool](Get-Command node -ErrorAction SilentlyContinue)
$WinStyle = if ($Silent) { "Hidden" } else { "Normal" }

if ($HasNode -and (Test-Path $NodeServer)) {
    $NodeArgs = @($NodeServer, "--port=$Port")
    if ($Lan) { $NodeArgs += "--lan" }
    if (-not $Silent) { Write-Host "Starting B Square Windows App (Node engine) on $Url ..." -ForegroundColor Cyan }
    $ServerProc = Start-Process -FilePath "node" -ArgumentList $NodeArgs -WorkingDirectory $ScriptDir -WindowStyle $WinStyle -PassThru
} else {
    if (-not $Silent) { Write-Host "Starting B Square Windows App (Built-in Windows Engine) on $Url ..." -ForegroundColor Cyan }
    $PsArgs = @("-NoProfile", "-ExecutionPolicy", "Bypass", "-File", $PsServer, "-Port", "$Port")
    $ServerProc = Start-Process -FilePath "powershell.exe" -ArgumentList $PsArgs -WorkingDirectory $ScriptDir -WindowStyle $WinStyle -PassThru
}

# Wait up to 8 seconds for local server health check
$Ready = $false
for ($i = 0; $i -lt 32; $i++) {
    Start-Sleep -Milliseconds 250
    try {
        $Resp = Invoke-RestMethod -Uri "$Url/api/health" -TimeoutSec 1
        if ($Resp.status -eq "ok") {
            $Ready = $true
            break
        }
    } catch {}
}

Open-BSquareWindow $Url

if (-not $Silent) {
    Write-Host ""
    Write-Host "B Square Windows App is live at $Url" -ForegroundColor Green
    Write-Host "Keep this window open while working, or use Install-BSquare-Windows.bat for background Start Menu launch." -ForegroundColor Gray
    $ServerProc.WaitForExit()
}
