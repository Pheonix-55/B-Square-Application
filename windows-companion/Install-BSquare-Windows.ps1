$ErrorActionPreference = "Stop"
$SourceDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$InstallDir = Join-Path $env:LOCALAPPDATA "BSquareBilling"

Write-Host "Installing / Upgrading B Square Billing in $InstallDir ..." -ForegroundColor Cyan
New-Item -ItemType Directory -Path $InstallDir -Force | Out-Null
New-Item -ItemType Directory -Path (Join-Path $InstallDir "backups") -Force | Out-Null

# Stop ANY running B Square local server (both PowerShell HttpListener/HTTP.sys and Node.js)
function Stop-RunningBSquareServers([string]$TargetDir, [int]$TargetPort = 4800) {
    $stoppedIds = New-Object System.Collections.Generic.HashSet[int]

    # 1) Stop via saved server.pid if present
    $pidFile = Join-Path $TargetDir "server.pid"
    if (Test-Path $pidFile) {
        try {
            $savedPid = [int](Get-Content -Path $pidFile -Raw -ErrorAction SilentlyContinue).Trim()
            if ($savedPid -gt 0 -and $savedPid -ne $PID) {
                $p = Get-Process -Id $savedPid -ErrorAction SilentlyContinue
                if ($p -and ($p.ProcessName -in @("node", "powershell", "pwsh"))) {
                    Write-Host "Stopping running B Square server (PID $savedPid)..." -ForegroundColor Yellow
                    Stop-Process -Id $savedPid -Force -ErrorAction SilentlyContinue
                    [void]$stoppedIds.Add($savedPid)
                }
            }
        } catch {}
    }

    # 2) Stop via Win32_Process CommandLine scan (catches PowerShell HttpListener running under HTTP.sys PID 4!)
    try {
        $procs = Get-CimInstance Win32_Process -ErrorAction SilentlyContinue
        if (-not $procs) { $procs = Get-WmiObject Win32_Process -ErrorAction SilentlyContinue }
        foreach ($p in $procs) {
            if (-not $p.ProcessId -or $p.ProcessId -eq $PID -or $stoppedIds.Contains([int]$p.ProcessId)) { continue }
            $cmd = [string]$p.CommandLine
            if (-not $cmd) { continue }
            $isBSquarePs = $cmd -match 'BSquare-Server\.ps1'
            $isBSquareNode = ($p.Name -match '^node') -and ($cmd -match 'server\.mjs') -and ($cmd -match 'BSquareBilling|windows-companion|BSquare-Windows-App')
            if ($isBSquarePs -or $isBSquareNode) {
                Write-Host "Stopping running B Square server (PID $($p.ProcessId))..." -ForegroundColor Yellow
                Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue
                [void]$stoppedIds.Add([int]$p.ProcessId)
            }
        }
    } catch {}

    # 3) Also check direct TCP port owner (for Node.js listeners)
    try {
        $conns = Get-NetTCPConnection -LocalPort $TargetPort -State Listen -ErrorAction SilentlyContinue
        foreach ($c in $conns) {
            if ($c.OwningProcess -and $c.OwningProcess -ne $PID -and -not $stoppedIds.Contains([int]$c.OwningProcess)) {
                $proc = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue
                if ($proc -and ($proc.ProcessName -in @("node", "powershell", "pwsh"))) {
                    Write-Host "Stopping running B Square server on port $TargetPort (PID $($proc.Id))..." -ForegroundColor Yellow
                    Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
                    [void]$stoppedIds.Add([int]$proc.Id)
                }
            }
        }
    } catch {}

    # Wait briefly for port to release
    for ($w = 0; $w -lt 12; $w++) {
        try {
            $null = Invoke-RestMethod -Uri "http://localhost:$TargetPort/api/health" -TimeoutSec 1 -ErrorAction Stop
            Start-Sleep -Milliseconds 250
        } catch {
            break
        }
    }
}

Stop-RunningBSquareServers -TargetDir $InstallDir -TargetPort 4800

# Copy app files (preserves existing backups/, .env, and update-config.json)
$ItemsToCopy = @(
    "server.mjs",
    "BSquare-Server.ps1",
    "Start-BSquare-Windows.ps1",
    "Start-BSquare-Windows.bat",
    "Install-BSquare-Windows.ps1",
    "Install-BSquare-Windows.bat",
    "Update-BSquare-Windows.ps1",
    "Update-BSquare-Windows.bat",
    "Launch-BSquare-Silent.vbs",
    "Create-Desktop-Shortcut.ps1",
    "Uninstall-BSquare-Windows.bat",
    "bsquare.ico",
    "README-WINDOWS.md",
    ".env.example",
    "version.json",
    "public",
    "config"
)

foreach ($item in $ItemsToCopy) {
    $src = Join-Path $SourceDir $item
    $dest = Join-Path $InstallDir $item
    if (Test-Path $src) {
        if (Test-Path $src -PathType Container) {
            New-Item -ItemType Directory -Path $dest -Force | Out-Null
            Copy-Item -Path (Join-Path $src "*") -Destination $dest -Recurse -Force
        } else {
            Copy-Item -Path $src -Destination $dest -Force
        }
    }
}

# If installed from full repo without ./config/, copy sibling Firebase config automatically
$ConfigDir = Join-Path $InstallDir "config"
$RepoRoot = Split-Path -Parent $SourceDir
$RepoGs = Join-Path $RepoRoot "app\google-services.json"
$RepoXml = Join-Path $RepoRoot "app\src\main\res\values\firebase_applet_config.xml"
if (-not (Test-Path (Join-Path $ConfigDir "google-services.json")) -and (Test-Path $RepoGs)) {
    New-Item -ItemType Directory -Path $ConfigDir -Force | Out-Null
    Copy-Item -Path $RepoGs -Destination (Join-Path $ConfigDir "google-services.json") -Force
}
if (-not (Test-Path (Join-Path $ConfigDir "firebase_applet_config.xml")) -and (Test-Path $RepoXml)) {
    New-Item -ItemType Directory -Path $ConfigDir -Force | Out-Null
    Copy-Item -Path $RepoXml -Destination (Join-Path $ConfigDir "firebase_applet_config.xml") -Force
}

# Initialize default update-config.json on first install (never overwrite existing user settings)
$UpdateCfgPath = Join-Path $InstallDir "update-config.json"
if (-not (Test-Path $UpdateCfgPath)) {
    @{
        manifestUrl   = ""
        autoUpdate    = $true
        lastCheckedAt = ""
    } | ConvertTo-Json -Depth 4 | Set-Content -Path $UpdateCfgPath -Encoding UTF8
}

$WshShell = New-Object -ComObject WScript.Shell
$TargetVbs = Join-Path $InstallDir "Launch-BSquare-Silent.vbs"
$UpdateBat = Join-Path $InstallDir "Update-BSquare-Windows.bat"
$IconPath = Join-Path $InstallDir "bsquare.ico"

# Desktop shortcut
$DesktopPath = [Environment]::GetFolderPath("Desktop")
$DesktopLnk = Join-Path $DesktopPath "B Square Billing.lnk"
$s1 = $WshShell.CreateShortcut($DesktopLnk)
$s1.TargetPath = "wscript.exe"
$s1.Arguments = "`"$TargetVbs`""
$s1.WorkingDirectory = $InstallDir
$s1.Description = "B Square and Associates - Windows Connected Billing App"
if (Test-Path $IconPath) { $s1.IconLocation = "$IconPath,0" }
$s1.Save()

# Start Menu shortcuts (Main App + One-Touch Updater)
$StartMenuDir = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs\B Square Billing"
New-Item -ItemType Directory -Path $StartMenuDir -Force | Out-Null
$StartLnk = Join-Path $StartMenuDir "B Square Billing.lnk"
$s2 = $WshShell.CreateShortcut($StartLnk)
$s2.TargetPath = "wscript.exe"
$s2.Arguments = "`"$TargetVbs`""
$s2.WorkingDirectory = $InstallDir
$s2.Description = "B Square and Associates - Windows Connected Billing App"
if (Test-Path $IconPath) { $s2.IconLocation = "$IconPath,0" }
$s2.Save()

$UpdateLnk = Join-Path $StartMenuDir "Update B Square Billing.lnk"
$s3 = $WshShell.CreateShortcut($UpdateLnk)
$s3.TargetPath = $UpdateBat
$s3.WorkingDirectory = $InstallDir
$s3.Description = "Check and install the latest B Square Billing update"
if (Test-Path $IconPath) { $s3.IconLocation = "$IconPath,0" }
$s3.Save()

Write-Host ""
Write-Host "Installation / Upgrade complete!" -ForegroundColor Green
Write-Host "  Desktop Icon : $DesktopLnk"
Write-Host "  Start Menu   : B Square Billing (+ One-Touch Updater)"
Write-Host "  Backups Path : $InstallDir\backups"
Write-Host ""
Write-Host "Launching B Square Billing Windows App..." -ForegroundColor Cyan
Start-Process "wscript.exe" -ArgumentList "`"$TargetVbs`""
