# B Square and Associates — Automatic One-Touch Windows Updater
# Supports:
#   1) HTTPS GitHub / release-manifest.json with SHA-256 verification
#   2) Local / OneDrive / Google Drive synced folder
#   3) Automatic scan of Downloads & Desktop for BSquare-Windows-App*.zip (zero setup)
#   4) Direct -ZipPath installation (including in-app Browse & Install .zip upload)
# Preserves all local backups/config, upgrades atomically, and relaunches automatically.

param(
    [switch]$CheckOnly,
    [switch]$AutoOnLaunch,
    [switch]$ApplyFromConfig,
    [switch]$NoRelaunch,
    [switch]$Silent,
    [string]$ManifestUrl = "",
    [string]$ZipPath = "",
    [int]$Port = 4800
)

$ErrorActionPreference = "Stop"
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$InstallDir = $ScriptDir
$VersionFile = Join-Path $InstallDir "version.json"
$ConfigFile = Join-Path $InstallDir "update-config.json"

Add-Type -AssemblyName System.IO.Compression.FileSystem

function Write-Log([string]$Msg, [string]$Color = "Gray") {
    if (-not $Silent -and -not $CheckOnly) {
        Write-Host $Msg -ForegroundColor $Color
    }
}

function Read-JsonFile([string]$Path, $Default) {
    if (-not (Test-Path $Path)) { return $Default }
    try {
        return Get-Content -Path $Path -Raw -Encoding UTF8 | ConvertFrom-Json
    } catch {
        return $Default
    }
}

function Normalize-ManifestSource([string]$Raw) {
    $v = ($Raw | Out-String).Trim()
    if (-not $v) { return "" }
    # Auto-convert GitHub repository URLs (e.g. https://github.com/user/repo) to raw release-manifest.json
    if ($v -match '^https://github\.com/([^/]+)/([^/]+?)(?:\.git)?/?$') {
        $owner = $Matches[1]
        $repo = $Matches[2]
        return "https://raw.githubusercontent.com/$owner/$repo/main/windows-app/release-manifest.json"
    }
    if ($v -match '^https://github\.com/([^/]+)/([^/]+)/tree/([^/]+)/?$') {
        $owner = $Matches[1]
        $repo = $Matches[2]
        $branch = $Matches[3]
        return "https://raw.githubusercontent.com/$owner/$repo/$branch/windows-app/release-manifest.json"
    }
    return $v
}

function Read-ZipVersionMetadata([string]$ArchivePath) {
    $zip = $null
    try {
        $zip = [System.IO.Compression.ZipFile]::OpenRead($ArchivePath)
        # Ensure this ZIP is actually a B Square Windows package or AI Studio project export
        $isBSquareArchive = $false
        $bestEntry = $null
        foreach ($e in $zip.Entries) {
            $norm = ($e.FullName -replace '\\', '/')
            if ($norm -match '(^|/)server\.mjs$' -or $norm -match '(^|/)BSquare-Windows-App\.zip$') {
                $isBSquareArchive = $true
            }
            if ($norm -match '(^|/)BSquare-Windows-App/version\.json$' -or
                $norm -match '(^|/)windows-companion/version\.json$' -or
                $norm -eq 'version.json' -or
                $norm -match '(^|/)windows-app/release-manifest\.json$' -or
                $norm -match '(^|/)app-release\.json$') {
                if (-not $bestEntry) { $bestEntry = $e }
            }
        }
        if ($isBSquareArchive -and $bestEntry) {
            $stream = $bestEntry.Open()
            $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::UTF8)
            $raw = $reader.ReadToEnd()
            $reader.Close()
            $stream.Close()
            $parsed = $raw | ConvertFrom-Json
            if ($parsed -and $parsed.versionCode) {
                return @{
                    versionName  = [string]$parsed.versionName
                    versionCode  = [int]$parsed.versionCode
                    releasedAt   = [string]$parsed.releasedAt
                    releaseNotes = [string]$parsed.releaseNotes
                }
            }
        }
    } catch {
        return $null
    } finally {
        if ($zip) { $zip.Dispose() }
    }
    return $null
}

function Find-LocalUpdateCandidate {
    $best = $null
    $userProfile = [Environment]::GetFolderPath("UserProfile")
    $parentWinApp = Join-Path (Split-Path -Parent $InstallDir) "windows-app"

    $scanDirs = @()
    foreach ($d in @(
        $parentWinApp,
        (Join-Path $userProfile "Downloads"),
        (Join-Path $userProfile "Desktop"),
        (Join-Path $userProfile "OneDrive\Downloads"),
        (Join-Path $userProfile "OneDrive\Desktop")
    )) {
        if ($d -and (Test-Path $d -PathType Container)) {
            $scanDirs += $d
        }
    }

    foreach ($dir in $scanDirs) {
        # Check release-manifest.json alongside BSquare-Windows-App.zip
        $mfPath = Join-Path $dir "release-manifest.json"
        if (Test-Path $mfPath -PathType Leaf) {
            try {
                $mf = Get-Content -Path $mfPath -Raw -Encoding UTF8 | ConvertFrom-Json
                $dlRef = if ($mf.downloadUrl) { [string]$mf.downloadUrl } else { "BSquare-Windows-App.zip" }
                $zipCandidate = if ([System.IO.Path]::IsPathRooted($dlRef)) { $dlRef } else { Join-Path $dir $dlRef }
                if ((Test-Path $zipCandidate -PathType Leaf) -and $mf.versionCode) {
                    $code = [int]$mf.versionCode
                    if (-not $best -or $code -gt $best.versionCode) {
                        $best = @{
                            versionName  = [string]$mf.versionName
                            versionCode  = $code
                            releasedAt   = [string]$mf.releasedAt
                            releaseNotes = [string]$mf.releaseNotes
                            sha256       = [string]$mf.sha256
                            zipPath      = $zipCandidate
                            sourceLabel  = "Local Folder ($dir)"
                        }
                    }
                }
            } catch {}
        }

        # Check recent .zip files (both BSquare-Windows-App*.zip and full exported project ZIPs)
        try {
            $zips = Get-ChildItem -Path $dir -Filter "*.zip" -File -ErrorAction SilentlyContinue |
                Where-Object { $_.Length -lt 80MB } |
                Sort-Object LastWriteTimeUtc -Descending |
                Select-Object -First 25
            foreach ($zf in $zips) {
                $meta = Read-ZipVersionMetadata $zf.FullName
                if ($meta -and $meta.versionCode) {
                    $code = [int]$meta.versionCode
                    if (-not $best -or $code -gt $best.versionCode) {
                        $best = @{
                            versionName  = $meta.versionName
                            versionCode  = $code
                            releasedAt   = $meta.releasedAt
                            releaseNotes = $meta.releaseNotes
                            sha256       = ""
                            zipPath      = $zf.FullName
                            sourceLabel  = "Downloaded Package ($($zf.Name))"
                        }
                    }
                }
            }
        } catch {}
    }

    return $best
}

function Stop-RunningBSquareServer([int]$TargetPort) {
    $stoppedIds = New-Object System.Collections.Generic.HashSet[int]

    $pidFile = Join-Path $InstallDir "server.pid"
    if (Test-Path $pidFile) {
        try {
            $savedPid = [int](Get-Content -Path $pidFile -Raw -ErrorAction SilentlyContinue).Trim()
            if ($savedPid -gt 0 -and $savedPid -ne $PID) {
                $p = Get-Process -Id $savedPid -ErrorAction SilentlyContinue
                if ($p -and ($p.ProcessName -in @("node", "powershell", "pwsh"))) {
                    Write-Log "Stopping running B Square local server (PID $savedPid)..." "Yellow"
                    Stop-Process -Id $savedPid -Force -ErrorAction SilentlyContinue
                    [void]$stoppedIds.Add($savedPid)
                }
            }
        } catch {}
    }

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
                Write-Log "Stopping running B Square local server (PID $($p.ProcessId))..." "Yellow"
                Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue
                [void]$stoppedIds.Add([int]$p.ProcessId)
            }
        }
    } catch {}

    try {
        $conns = Get-NetTCPConnection -LocalPort $TargetPort -State Listen -ErrorAction SilentlyContinue
        foreach ($c in $conns) {
            if ($c.OwningProcess -and $c.OwningProcess -ne $PID -and -not $stoppedIds.Contains([int]$c.OwningProcess)) {
                $proc = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue
                if ($proc -and ($proc.ProcessName -in @("node", "powershell", "pwsh"))) {
                    Write-Log "Stopping running B Square local server (PID $($proc.Id))..." "Yellow"
                    Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
                    [void]$stoppedIds.Add([int]$proc.Id)
                }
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

function Expand-ZipSafely([string]$ArchivePath, [string]$DestDir) {
    $fullDest = [System.IO.Path]::GetFullPath($DestDir).TrimEnd('\') + '\'
    $zip = [System.IO.Compression.ZipFile]::OpenRead($ArchivePath)
    try {
        foreach ($entry in $zip.Entries) {
            $targetPath = [System.IO.Path]::GetFullPath((Join-Path $DestDir $entry.FullName))
            if (-not $targetPath.StartsWith($fullDest, [System.StringComparison]::OrdinalIgnoreCase)) {
                throw "Security error: archive contains unsafe path $($entry.FullName)"
            }
            if ($entry.FullName.EndsWith("/") -or $entry.FullName.EndsWith("\")) {
                New-Item -ItemType Directory -Path $targetPath -Force | Out-Null
            } else {
                $parent = Split-Path -Parent $targetPath
                if ($parent -and -not (Test-Path $parent)) {
                    New-Item -ItemType Directory -Path $parent -Force | Out-Null
                }
                [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $targetPath, $true)
            }
        }
    } finally {
        $zip.Dispose()
    }
}

function Resolve-PayloadRoot([string]$ExtractDir, [string]$TempBase) {
    if (Test-Path (Join-Path $ExtractDir "BSquare-Windows-App\server.mjs")) {
        return Join-Path $ExtractDir "BSquare-Windows-App"
    }
    if (Test-Path (Join-Path $ExtractDir "server.mjs")) {
        return $ExtractDir
    }
    if (Test-Path (Join-Path $ExtractDir "windows-companion\server.mjs")) {
        return Join-Path $ExtractDir "windows-companion"
    }
    # Support full AI Studio project export ZIPs containing windows-app/BSquare-Windows-App.zip
    $nestedZip = Get-ChildItem -Path $ExtractDir -Filter "BSquare-Windows-App.zip" -Recurse -File -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($nestedZip) {
        $innerDir = Join-Path $TempBase "nested"
        New-Item -ItemType Directory -Path $innerDir -Force | Out-Null
        Expand-ZipSafely $nestedZip.FullName $innerDir
        if (Test-Path (Join-Path $innerDir "BSquare-Windows-App\server.mjs")) {
            return Join-Path $innerDir "BSquare-Windows-App"
        }
        if (Test-Path (Join-Path $innerDir "server.mjs")) {
            return $innerDir
        }
    }
    # Search one level deeper for a single root folder export
    $foundServer = Get-ChildItem -Path $ExtractDir -Filter "server.mjs" -Recurse -File -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($foundServer) {
        return $foundServer.DirectoryName
    }
    throw "This ZIP file does not contain a valid B Square Windows Desktop package."
}

function Apply-ExtractedPayload([string]$SourceRoot, [string]$TargetDir) {
    $ItemsToUpdate = @(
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
        "public"
    )

    foreach ($item in $ItemsToUpdate) {
        $src = Join-Path $SourceRoot $item
        $dest = Join-Path $TargetDir $item
        if (Test-Path $src) {
            if (Test-Path $src -PathType Container) {
                New-Item -ItemType Directory -Path $dest -Force | Out-Null
                Copy-Item -Path (Join-Path $src "*") -Destination $dest -Recurse -Force
            } else {
                Copy-Item -Path $src -Destination $dest -Force
            }
        }
    }

    # Update bundled Firebase config only if valid (never overwrite with remix placeholder)
    $srcGs = Join-Path $SourceRoot "config\google-services.json"
    $srcXml = Join-Path $SourceRoot "config\firebase_applet_config.xml"
    $destCfgDir = Join-Path $TargetDir "config"
    if (Test-Path $srcGs) {
        $rawGs = Get-Content -Path $srcGs -Raw -Encoding UTF8
        if ($rawGs -and ($rawGs -notmatch '"remixed-project-id"')) {
            New-Item -ItemType Directory -Path $destCfgDir -Force | Out-Null
            Copy-Item -Path $srcGs -Destination (Join-Path $destCfgDir "google-services.json") -Force
        }
    }
    if (Test-Path $srcXml) {
        New-Item -ItemType Directory -Path $destCfgDir -Force | Out-Null
        Copy-Item -Path $srcXml -Destination (Join-Path $destCfgDir "firebase_applet_config.xml") -Force
    }
}

$CurrentVer = Read-JsonFile $VersionFile @{ versionName = "1.0.0"; versionCode = 1; releasedAt = ""; releaseNotes = "" }
$UpdateCfg = Read-JsonFile $ConfigFile @{ manifestUrl = ""; autoUpdate = $true; lastCheckedAt = "" }
$CurrentCode = [int]$CurrentVer.versionCode
$CurrentName = [string]$CurrentVer.versionName

$EffectiveSource = Normalize-ManifestSource $(if ($ManifestUrl) { $ManifestUrl } else { [string]$UpdateCfg.manifestUrl })

if ($AutoOnLaunch) {
    if (-not $UpdateCfg.autoUpdate) {
        exit 0
    }
    if (-not $EffectiveSource -and -not $ZipPath) {
        # Zero-setup auto-update on launch: if user downloaded a newer BSquare-Windows-App.zip into Downloads, install it!
        $localAuto = Find-LocalUpdateCandidate
        if ($localAuto -and ($localAuto.versionCode -gt $CurrentCode)) {
            $ZipPath = $localAuto.zipPath
        } else {
            exit 0
        }
    }
}

# Direct ZIP installation mode (local file, Downloads auto-detect, or in-app uploaded ZIP)
if ($ZipPath) {
    if (-not (Test-Path $ZipPath -PathType Leaf)) {
        throw "Update ZIP file not found: $ZipPath"
    }
    $TempStage = Join-Path ([System.IO.Path]::GetTempPath()) ("bsquare-update-" + [Guid]::NewGuid().ToString("N"))
    New-Item -ItemType Directory -Path $TempStage -Force | Out-Null
    try {
        Write-Log "Extracting update package..." "Cyan"
        $ExtractDir = Join-Path $TempStage "extracted"
        New-Item -ItemType Directory -Path $ExtractDir -Force | Out-Null
        Expand-ZipSafely $ZipPath $ExtractDir
        $PayloadRoot = Resolve-PayloadRoot $ExtractDir $TempStage
        Stop-RunningBSquareServer $Port
        Apply-ExtractedPayload $PayloadRoot $InstallDir
        Write-Log "B Square Windows App updated successfully!" "Green"
    } finally {
        Remove-Item -Path $TempStage -Recurse -Force -ErrorAction SilentlyContinue
        # Clean up uploaded temp zip if inside %TEMP%\bsquare-upload-*.zip
        try {
            $leaf = Split-Path -Leaf $ZipPath
            if ($leaf -like "bsquare-upload-*.zip") {
                Remove-Item -Path $ZipPath -Force -ErrorAction SilentlyContinue
            }
        } catch {}
    }
    if (-not $NoRelaunch) {
        Start-Process "wscript.exe" -ArgumentList "`"$(Join-Path $InstallDir 'Launch-BSquare-Silent.vbs')`""
    }
    exit 0
}

# If no remote/custom Update Source is configured, automatically scan local Downloads & Desktop!
if (-not $EffectiveSource) {
    $localCand = Find-LocalUpdateCandidate
    $nowIso = (Get-Date).ToUniversalTime().ToString("o")
    try {
        $updatedCfg = @{
            manifestUrl   = [string]$UpdateCfg.manifestUrl
            autoUpdate    = [bool]($UpdateCfg.autoUpdate -ne $false)
            lastCheckedAt = $nowIso
        }
        ($updatedCfg | ConvertTo-Json -Depth 6) | Set-Content -Path $ConfigFile -Encoding UTF8
    } catch {}

    $hasLocalUpdate = [bool]($localCand -and ($localCand.versionCode -gt $CurrentCode))

    if ($CheckOnly) {
        @{
            ok                 = $true
            updateAvailable    = $hasLocalUpdate
            scannedLocal       = $true
            currentVersionName = $CurrentName
            currentVersionCode = $CurrentCode
            latestVersionName  = if ($localCand) { $localCand.versionName } else { $CurrentName }
            latestVersionCode  = if ($localCand) { $localCand.versionCode } else { $CurrentCode }
            releasedAt         = if ($localCand) { $localCand.releasedAt } else { [string]$CurrentVer.releasedAt }
            releaseNotes       = if ($hasLocalUpdate) { $localCand.releaseNotes } else { "" }
            detectedZipPath    = if ($hasLocalUpdate) { $localCand.zipPath } else { "" }
            sourceLabel        = if ($localCand) { $localCand.sourceLabel } else { "Downloads & Desktop Scan" }
            checkedAt          = $nowIso
            message            = if ($hasLocalUpdate) {
                "Found B Square v$($localCand.versionName) (Build $($localCand.versionCode)) in $($localCand.sourceLabel)."
            } else {
                "You are running v$CurrentName (Build $CurrentCode). No newer package was found in Downloads. Download a newer BSquare-Windows-App.zip, use 'Install from ZIP File', or add a GitHub repo for automatic cloud updates."
            }
        } | ConvertTo-Json -Depth 6 -Compress
        exit 0
    }

    if ($hasLocalUpdate) {
        Write-Log "Found local update package: $($localCand.zipPath)" "Cyan"
        & $MyInvocation.MyCommand.Path -ZipPath $localCand.zipPath -Port $Port -NoRelaunch:$NoRelaunch -Silent:$Silent
        exit $LASTEXITCODE
    }

    Write-Log "B Square Windows App is up to date (v$CurrentName, Build $CurrentCode). No newer ZIP found in Downloads." "Green"
    exit 0
}

# Resolve manifest from either HTTPS URL or local/cloud-synced folder (OneDrive/Google Drive/Downloads)
$Manifest = $null
$IsRemote = $EffectiveSource -match '^https://'
$LocalFolderBase = ""

if ($IsRemote) {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $TimeoutSec = if ($AutoOnLaunch) { 4 } else { 15 }
    $Manifest = Invoke-RestMethod -Uri $EffectiveSource -TimeoutSec $TimeoutSec -Headers @{ "Cache-Control" = "no-cache" }
} elseif (Test-Path $EffectiveSource) {
    if (Test-Path $EffectiveSource -PathType Container) {
        $LocalFolderBase = $EffectiveSource
        $CandidateManifest = Join-Path $EffectiveSource "release-manifest.json"
        if (-not (Test-Path $CandidateManifest)) {
            $CandidateManifest = Join-Path $EffectiveSource "windows-app\release-manifest.json"
            if (Test-Path $CandidateManifest) { $LocalFolderBase = Join-Path $EffectiveSource "windows-app" }
        }
        if (Test-Path $CandidateManifest) {
            $Manifest = Get-Content -Path $CandidateManifest -Raw -Encoding UTF8 | ConvertFrom-Json
        } else {
            throw "Could not find release-manifest.json inside folder: $EffectiveSource"
        }
    } elseif ($EffectiveSource.EndsWith(".json", [System.StringComparison]::OrdinalIgnoreCase)) {
        $LocalFolderBase = Split-Path -Parent $EffectiveSource
        $Manifest = Get-Content -Path $EffectiveSource -Raw -Encoding UTF8 | ConvertFrom-Json
    } elseif ($EffectiveSource.EndsWith(".zip", [System.StringComparison]::OrdinalIgnoreCase)) {
        $zipMeta = Read-ZipVersionMetadata $EffectiveSource
        $Manifest = [PSCustomObject]@{
            versionName  = if ($zipMeta) { $zipMeta.versionName } else { "Local Package" }
            versionCode  = if ($zipMeta) { [int]$zipMeta.versionCode } else { ($CurrentCode + 1) }
            releasedAt   = if ($zipMeta) { $zipMeta.releasedAt } else { (Get-Item $EffectiveSource).LastWriteTimeUtc.ToString("o") }
            releaseNotes = if ($zipMeta -and $zipMeta.releaseNotes) { $zipMeta.releaseNotes } else { "Local update package: $(Split-Path -Leaf $EffectiveSource)" }
            downloadUrl  = $EffectiveSource
            sha256       = ""
        }
    } else {
        throw "Unsupported local update source: $EffectiveSource"
    }
} else {
    throw "Update source must be an HTTPS URL (https://...) or an existing local folder/file path."
}

$LatestCode = [int]$Manifest.versionCode
$LatestName = [string]$Manifest.versionName
$HasUpdate = $LatestCode -gt $CurrentCode
$NowIso = (Get-Date).ToUniversalTime().ToString("o")

# Record last check timestamp in update-config.json
try {
    $updatedCfg = @{
        manifestUrl   = [string]$UpdateCfg.manifestUrl
        autoUpdate    = [bool]($UpdateCfg.autoUpdate -ne $false)
        lastCheckedAt = $NowIso
    }
    ($updatedCfg | ConvertTo-Json -Depth 6) | Set-Content -Path $ConfigFile -Encoding UTF8
} catch {}

if ($CheckOnly) {
    @{
        ok                 = $true
        updateAvailable    = $HasUpdate
        scannedLocal       = (-not $IsRemote)
        currentVersionName = $CurrentName
        currentVersionCode = $CurrentCode
        latestVersionName  = $LatestName
        latestVersionCode  = $LatestCode
        releasedAt         = [string]$Manifest.releasedAt
        releaseNotes       = [string]$Manifest.releaseNotes
        sha256             = [string]$Manifest.sha256
        manifestUrl        = $EffectiveSource
        sourceLabel        = if ($IsRemote) { "Cloud Release Feed" } else { "Configured Local Source" }
        checkedAt          = $NowIso
    } | ConvertTo-Json -Depth 6 -Compress
    exit 0
}

if (-not $HasUpdate) {
    Write-Log "B Square Windows App is already up to date (v$CurrentName, Build $CurrentCode)." "Green"
    exit 0
}

Write-Log "New update found: v$LatestName (Build $LatestCode). Installing..." "Cyan"

$TempStage = Join-Path ([System.IO.Path]::GetTempPath()) ("bsquare-update-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $TempStage -Force | Out-Null
$DownloadedZip = Join-Path $TempStage "BSquare-Windows-App.zip"

try {
    $dlRef = [string]$Manifest.downloadUrl
    if (-not $dlRef) { $dlRef = "BSquare-Windows-App.zip" }

    if ($IsRemote) {
        if ($dlRef -match '^https://') {
            $DownloadUri = $dlRef
        } elseif ($dlRef -match '^http://') {
            throw "Blocked insecure HTTP update download URL. HTTPS is required."
        } else {
            $baseUri = [System.Uri]$EffectiveSource
            $DownloadUri = ([System.Uri]::new($baseUri, $dlRef)).AbsoluteUri
        }
        if ($DownloadUri -notmatch '^https://') {
            throw "Update package URL must use HTTPS."
        }
        Write-Log "Downloading $DownloadUri ..." "Cyan"
        Invoke-WebRequest -Uri $DownloadUri -OutFile $DownloadedZip -TimeoutSec 60 -UseBasicParsing
    } else {
        $srcZip = if ([System.IO.Path]::IsPathRooted($dlRef)) { $dlRef } else { Join-Path $LocalFolderBase $dlRef }
        if (-not (Test-Path $srcZip -PathType Leaf)) {
            throw "Update ZIP not found at $srcZip"
        }
        Copy-Item -Path $srcZip -Destination $DownloadedZip -Force
    }

    # Verify SHA-256 integrity if provided in release-manifest.json
    $ExpectedSha = ([string]$Manifest.sha256).Trim().ToLowerInvariant()
    if ($ExpectedSha) {
        $ActualSha = (Get-FileHash -Path $DownloadedZip -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($ActualSha -ne $ExpectedSha) {
            throw "Update integrity check failed (SHA-256 mismatch). Aborting update for safety."
        }
        Write-Log "SHA-256 checksum verified." "Green"
    }

    $ExtractDir = Join-Path $TempStage "extracted"
    New-Item -ItemType Directory -Path $ExtractDir -Force | Out-Null
    Expand-ZipSafely $DownloadedZip $ExtractDir
    $PayloadRoot = Resolve-PayloadRoot $ExtractDir $TempStage

    Stop-RunningBSquareServer $Port
    Apply-ExtractedPayload $PayloadRoot $InstallDir
    Write-Log "Updated to B Square v$LatestName (Build $LatestCode)!" "Green"
} finally {
    Remove-Item -Path $TempStage -Recurse -Force -ErrorAction SilentlyContinue
}

if (-not $NoRelaunch) {
    Write-Log "Relaunching updated B Square Windows App..." "Cyan"
    Start-Process "wscript.exe" -ArgumentList "`"$(Join-Path $InstallDir 'Launch-BSquare-Silent.vbs')`""
}
