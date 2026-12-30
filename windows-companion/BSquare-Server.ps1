# B Square and Associates - Zero-Install Native Windows Server (.NET HttpListener)
# Runs natively on Windows 10 / 11 with NO external installs (used automatically if Node.js is absent).

param(
    [int]$Port = 4800
)

$ErrorActionPreference = "Stop"
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$PublicDir = [System.IO.Path]::GetFullPath((Join-Path $ScriptDir "public"))
$BackupsDir = [System.IO.Path]::GetFullPath((Join-Path $ScriptDir "backups"))
$RepoRoot = [System.IO.Path]::GetFullPath((Join-Path $ScriptDir ".."))
$VersionFile = Join-Path $ScriptDir "version.json"
$UpdateConfigFile = Join-Path $ScriptDir "update-config.json"
$SmtpConfigFile = Join-Path $ScriptDir "smtp-config.json"
$ReminderLogFile = Join-Path $ScriptDir "reminder-log.json"
$UpdaterScript = Join-Path $ScriptDir "Update-BSquare-Windows.ps1"
$StartedAt = (Get-Date).ToUniversalTime().ToString("o")

$MimeTypes = @{
    ".html"        = "text/html; charset=utf-8"
    ".css"         = "text/css; charset=utf-8"
    ".js"          = "application/javascript; charset=utf-8"
    ".mjs"         = "application/javascript; charset=utf-8"
    ".json"        = "application/json; charset=utf-8"
    ".svg"         = "image/svg+xml"
    ".png"         = "image/png"
    ".ico"         = "image/x-icon"
    ".webmanifest" = "application/manifest+json; charset=utf-8"
}

function Parse-DotEnv([string]$Path) {
    $map = @{}
    if (-not (Test-Path $Path)) { return $map }
    foreach ($line in Get-Content -Path $Path -Encoding UTF8) {
        $t = $line.Trim()
        if (-not $t -or $t.StartsWith("#")) { continue }
        $idx = $t.IndexOf("=")
        if ($idx -le 0) { continue }
        $k = $t.Substring(0, $idx).Trim()
        $v = $t.Substring($idx + 1).Trim().Trim('"').Trim("'")
        $map[$k] = $v
    }
    return $map
}

function Get-FirebaseClientConfig {
    $envFile = Parse-DotEnv (Join-Path $ScriptDir ".env")
    $getVal = {
        param([string]$Name)
        $fromEnv = [Environment]::GetEnvironmentVariable($Name)
        if ($fromEnv) { return $fromEnv.Trim() }
        if ($envFile.ContainsKey($Name)) { return [string]$envFile[$Name] }
        return ""
    }

    $projectId = & $getVal "FIREBASE_PROJECT_ID"
    $apiKey = & $getVal "FIREBASE_API_KEY"
    $storageBucket = & $getVal "FIREBASE_STORAGE_BUCKET"
    $messagingSenderId = & $getVal "FIREBASE_MESSAGING_SENDER_ID"
    $appId = & $getVal "FIREBASE_APP_ID"
    $authDomain = & $getVal "FIREBASE_AUTH_DOMAIN"
    $databaseId = & $getVal "FIREBASE_DATABASE_ID"
    $source = "environment"

    $webCfgPath = Join-Path $ScriptDir "firebase-web-config.json"
    if (Test-Path $webCfgPath) {
        try {
            $cfg = Get-Content -Path $webCfgPath -Raw -Encoding UTF8 | ConvertFrom-Json
            if (-not $projectId -and $cfg.projectId) { $projectId = [string]$cfg.projectId }
            if (-not $apiKey -and $cfg.apiKey) { $apiKey = [string]$cfg.apiKey }
            if (-not $storageBucket -and $cfg.storageBucket) { $storageBucket = [string]$cfg.storageBucket }
            if (-not $messagingSenderId -and $cfg.messagingSenderId) { $messagingSenderId = [string]$cfg.messagingSenderId }
            if (-not $appId -and $cfg.appId) { $appId = [string]$cfg.appId }
            if (-not $authDomain -and $cfg.authDomain) { $authDomain = [string]$cfg.authDomain }
            if (-not $databaseId -and $cfg.databaseId) { $databaseId = [string]$cfg.databaseId }
            $source = "firebase-web-config.json"
        } catch {}
    }

    $gsCandidates = @(
        (Join-Path $ScriptDir "config\google-services.json"),
        (Join-Path $RepoRoot "app\google-services.json")
    )
    foreach ($gsPath in $gsCandidates) {
        if ((-not $apiKey -or -not $projectId) -and (Test-Path $gsPath)) {
            try {
                $gs = Get-Content -Path $gsPath -Raw -Encoding UTF8 | ConvertFrom-Json
                if (-not $projectId -and $gs.project_info.project_id) { $projectId = [string]$gs.project_info.project_id }
                if (-not $storageBucket -and $gs.project_info.storage_bucket) { $storageBucket = [string]$gs.project_info.storage_bucket }
                if (-not $messagingSenderId -and $gs.project_info.project_number) { $messagingSenderId = [string]$gs.project_info.project_number }
                if ($gs.client -and $gs.client.Count -gt 0) {
                    $c0 = $gs.client[0]
                    if (-not $apiKey -and $c0.api_key -and $c0.api_key.Count -gt 0) { $apiKey = [string]$c0.api_key[0].current_key }
                    if (-not $appId -and $c0.client_info.mobilesdk_app_id) { $appId = [string]$c0.client_info.mobilesdk_app_id }
                }
                $source = "bundled-project-config"
            } catch {}
        }
    }

    $xmlCandidates = @(
        (Join-Path $ScriptDir "config\firebase_applet_config.xml"),
        (Join-Path $RepoRoot "app\src\main\res\values\firebase_applet_config.xml")
    )
    foreach ($xmlPath in $xmlCandidates) {
        if (-not $databaseId -and (Test-Path $xmlPath)) {
            try {
                $rawXml = Get-Content -Path $xmlPath -Raw -Encoding UTF8
                if ($rawXml -match 'name="firestore_database_id"[^>]*>([^<]+)<') {
                    $databaseId = $Matches[1].Trim()
                }
            } catch {}
        }
    }

    if (-not $authDomain -and $projectId) {
        $authDomain = "$projectId.firebaseapp.com"
    }

    $ready = [bool]($apiKey -and $projectId -and $databaseId)
    return @{
        ready            = $ready
        configSource     = $source
        firebase         = @{
            apiKey            = $apiKey
            authDomain        = $authDomain
            projectId         = $projectId
            storageBucket     = $storageBucket
            messagingSenderId = $messagingSenderId
            appId             = $appId
        }
        databaseId       = $databaseId
        superAdminEmail  = "balathegreat5599@gmail.com"
        supportEmail     = "bsquareandassociates@gmail.com"
        defaultSignatory = "Balamuruga B"
    }
}

function Set-SecurityHeaders($Response) {
    $Response.Headers["X-Content-Type-Options"] = "nosniff"
    $Response.Headers["Referrer-Policy"] = "strict-origin-when-cross-origin"
    $Response.Headers["Content-Security-Policy"] = (
        "default-src 'self'; " +
        "script-src 'self' https://www.gstatic.com https://apis.google.com; " +
        "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; " +
        "font-src 'self' https://fonts.gstatic.com; " +
        "img-src 'self' data: https://lh3.googleusercontent.com https://*.googleusercontent.com; " +
        "connect-src 'self' https://*.googleapis.com https://*.firebaseio.com https://*.firebaseapp.com https://securetoken.googleapis.com https://identitytoolkit.googleapis.com wss://*.firebaseio.com; " +
        "frame-src 'self' https://*.firebaseapp.com https://accounts.google.com https://apis.google.com"
    )
}

function Send-Json($Response, [int]$StatusCode, $Payload) {
    Set-SecurityHeaders $Response
    $Response.StatusCode = $StatusCode
    $Response.ContentType = "application/json; charset=utf-8"
    $Response.Headers["Cache-Control"] = "no-store"
    $json = $Payload | ConvertTo-Json -Depth 12 -Compress
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($json)
    $Response.ContentLength64 = $bytes.Length
    $Response.OutputStream.Write($bytes, 0, $bytes.Length)
    $Response.OutputStream.Close()
}

function Test-AllowedLocalOrigin([string]$Origin) {
    if (-not $Origin) { return $true }
    try {
        $u = [System.Uri]$Origin
        $h = $u.Host.ToLowerInvariant()
        return ($h -eq "localhost" -or $h -eq "127.0.0.1")
    } catch {
        return $false
    }
}

function Get-AppVersionInfo {
    foreach ($candidate in @($VersionFile, (Join-Path $RepoRoot "app-release.json"))) {
        if (Test-Path $candidate) {
            try {
                $v = Get-Content -Path $candidate -Raw -Encoding UTF8 | ConvertFrom-Json
                return @{
                    versionName  = [string]$v.versionName
                    versionCode  = [int]$v.versionCode
                    releasedAt   = [string]$v.releasedAt
                    releaseNotes = [string]$v.releaseNotes
                }
            } catch {}
        }
    }
    return @{ versionName = "1.0.0"; versionCode = 1; releasedAt = ""; releaseNotes = "" }
}

function Get-UpdateConfigInfo {
    if (Test-Path $UpdateConfigFile) {
        try {
            $c = Get-Content -Path $UpdateConfigFile -Raw -Encoding UTF8 | ConvertFrom-Json
            return @{
                manifestUrl   = [string]$c.manifestUrl
                autoUpdate    = [bool]($c.autoUpdate -ne $false)
                lastCheckedAt = [string]$c.lastCheckedAt
            }
        } catch {}
    }
    return @{ manifestUrl = ""; autoUpdate = $true; lastCheckedAt = "" }
}

function Normalize-UpdateSource([string]$Raw) {
    $v = ($Raw | Out-String).Trim()
    if (-not $v) { return "" }
    if ($v -match '^https://github\.com/([^/]+)/([^/]+?)(?:\.git)?/?$') {
        return "https://raw.githubusercontent.com/$($Matches[1])/$($Matches[2])/main/windows-app/release-manifest.json"
    }
    if ($v -match '^https://github\.com/([^/]+)/([^/]+)/tree/([^/]+)/?$') {
        return "https://raw.githubusercontent.com/$($Matches[1])/$($Matches[2])/$($Matches[3])/windows-app/release-manifest.json"
    }
    return $v
}

function Get-SmtpConfigRaw {
    $defaults = @{
        enabled         = $false
        autoSendDaily   = $false
        dailyHour       = 10
        host            = "smtp.gmail.com"
        port            = 465
        secure          = $true
        user            = ""
        pass            = ""
        fromName        = "B Square and Associates"
        ccSelf          = $true
        lastAutoRunDate = ""
        updatedAt       = ""
    }
    if (Test-Path $SmtpConfigFile) {
        try {
            $c = Get-Content -Path $SmtpConfigFile -Raw -Encoding UTF8 | ConvertFrom-Json
            return @{
                enabled         = [bool]$c.enabled
                autoSendDaily   = [bool]$c.autoSendDaily
                dailyHour       = [int]($c.dailyHour)
                host            = if ($c.host) { [string]$c.host } else { "smtp.gmail.com" }
                port            = if ($c.port) { [int]$c.port } else { 465 }
                secure          = [bool]($c.secure -ne $false)
                user            = [string]$c.user
                pass            = [string]$c.pass
                fromName        = if ($c.fromName) { [string]$c.fromName } else { "B Square and Associates" }
                ccSelf          = [bool]($c.ccSelf -ne $false)
                lastAutoRunDate = [string]$c.lastAutoRunDate
                updatedAt       = [string]$c.updatedAt
            }
        } catch {}
    }
    return $defaults
}

function Get-PublicSmtpConfig($cfg) {
    $hasPw = [bool]($cfg.pass -and $cfg.pass.Length -gt 0)
    return @{
        enabled         = [bool]$cfg.enabled
        autoSendDaily   = [bool]$cfg.autoSendDaily
        dailyHour       = [int]$cfg.dailyHour
        host            = [string]$cfg.host
        port            = [int]$cfg.port
        secure          = [bool]$cfg.secure
        user            = [string]$cfg.user
        fromName        = [string]$cfg.fromName
        ccSelf          = [bool]$cfg.ccSelf
        lastAutoRunDate = [string]$cfg.lastAutoRunDate
        updatedAt       = [string]$cfg.updatedAt
        hasPassword     = $hasPw
        configured      = [bool]($cfg.enabled -and $cfg.host -and $cfg.user -and $hasPw)
    }
}

function Get-ReminderLogs {
    if (Test-Path $ReminderLogFile) {
        try {
            $arr = Get-Content -Path $ReminderLogFile -Raw -Encoding UTF8 | ConvertFrom-Json
            if ($arr) { return @($arr) }
        } catch {}
    }
    return @()
}

function Add-ReminderLog([string]$Channel, [string]$Mode, [string]$InvoiceNumber, [string]$ClientName, [string]$Recipient, [string]$Tone, [string]$Status, [string]$ErrorText = "") {
    $logs = @(Get-ReminderLogs)
    $entry = @{
        id            = "$([DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds())"
        timestamp     = (Get-Date).ToUniversalTime().ToString("o")
        channel       = $Channel
        mode          = $Mode
        invoiceNumber = $InvoiceNumber
        clientName    = $ClientName
        recipient     = $Recipient
        tone          = $Tone
        status        = $Status
        error         = $ErrorText
    }
    $next = @($entry) + $logs
    if ($next.Count -gt 150) { $next = $next[0..149] }
    try { ($next | ConvertTo-Json -Depth 6) | Set-Content -Path $ReminderLogFile -Encoding UTF8 } catch {}
    return $next
}

function Get-DeepExceptionMessage($Exception) {
    $parts = @()
    $cur = $Exception
    $depth = 0
    while ($null -ne $cur -and $depth -lt 5) {
        $m = ([string]$cur.Message).Trim()
        if ($m -and ($parts -notcontains $m)) { $parts += $m }
        $cur = $cur.InnerException
        $depth++
    }
    return ($parts -join " -> ")
}

function Send-RawImplicitTlsSmtp([string]$HostName, [int]$Port, [string]$FromAddr, [string]$Password, [string]$DisplayName, [string[]]$ToList, [string[]]$CcList, [string]$Subject, [string]$Body) {
    $tcp = $null
    $ssl = $null
    $reader = $null
    $writer = $null
    try {
        [System.Net.ServicePointManager]::SecurityProtocol = [System.Net.ServicePointManager]::SecurityProtocol -bor [System.Net.SecurityProtocolType]::Tls12
        $tcp = New-Object System.Net.Sockets.TcpClient
        $ar = $tcp.BeginConnect($HostName, $Port, $null, $null)
        if (-not $ar.AsyncWaitHandle.WaitOne(12000, $false)) { throw "Timed out connecting to $HostName`:$Port." }
        $tcp.EndConnect($ar)
        $tcp.ReceiveTimeout = 15000
        $tcp.SendTimeout = 15000
        $ssl = New-Object System.Net.Security.SslStream($tcp.GetStream(), $false)
        $ssl.AuthenticateAsClient($HostName)
        $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
        $reader = New-Object System.IO.StreamReader($ssl, $utf8NoBom)
        $writer = New-Object System.IO.StreamWriter($ssl, $utf8NoBom)
        $writer.NewLine = "`r`n"
        $writer.AutoFlush = $true

        $readReply = {
            $lines = @()
            $code = 0
            while ($true) {
                $line = $reader.ReadLine()
                if ($null -eq $line) { throw "SMTP server closed connection unexpectedly." }
                $lines += $line
                if ($line -match '^(\d{3})(?: |$)') {
                    $code = [int]$Matches[1]
                    if ($line.Length -lt 4 -or $line[3] -eq ' ') { break }
                }
            }
            return @{ code = $code; raw = ($lines -join " | ") }
        }

        $cmd = {
            param([string]$Text, [int[]]$Expected)
            $writer.WriteLine($Text)
            $r = & $readReply
            if ($Expected -notcontains $r.code) {
                throw "SMTP error ($($r.code)): $($r.raw)"
            }
            return $r
        }

        $greet = & $readReply
        if ($greet.code -ne 220) { throw "SMTP greeting failed ($($greet.code)): $($greet.raw)" }
        [void](& $cmd "EHLO bsquare.local" @(250))
        [void](& $cmd "AUTH LOGIN" @(334))
        [void](& $cmd ([Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($FromAddr))) @(334))
        [void](& $cmd ([Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($Password))) @(235))
        [void](& $cmd "MAIL FROM:<$FromAddr>" @(250))
        foreach ($rcpt in ($ToList + $CcList)) {
            [void](& $cmd "RCPT TO:<$rcpt>" @(250, 251))
        }
        [void](& $cmd "DATA" @(354))

        $subjEnc = "=?UTF-8?B?" + [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes(($Subject -replace '[\r\n]+', ' '))) + "?="
        $fromEnc = "=?UTF-8?B?" + [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes(($DisplayName -replace '[\r\n]+', ' '))) + "?="
        $bodyNorm = ($Body -replace "`r?`n", "`r`n")
        $bodyB64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($bodyNorm), [System.Base64FormattingOptions]::InsertLineBreaks)
        $headers = @(
            "From: $fromEnc <$FromAddr>",
            "To: $($ToList -join ', ')"
        )
        if ($CcList.Count -gt 0) { $headers += "Cc: $($CcList -join ', ')" }
        $headers += @(
            "Reply-To: $FromAddr",
            "Subject: $subjEnc",
            "Date: $([DateTime]::UtcNow.ToString('r'))",
            "MIME-Version: 1.0",
            "Content-Type: text/plain; charset=`"UTF-8`"",
            "Content-Transfer-Encoding: base64",
            "",
            $bodyB64,
            "."
        )
        $writer.WriteLine(($headers -join "`r`n"))
        $done = & $readReply
        if ($done.code -ne 250) { throw "Message rejected ($($done.code)): $($done.raw)" }
        try { [void](& $cmd "QUIT" @(221, 250)) } catch {}
    } finally {
        if ($writer) { try { $writer.Dispose() } catch {} }
        if ($reader) { try { $reader.Dispose() } catch {} }
        if ($ssl) { try { $ssl.Dispose() } catch {} }
        if ($tcp) { try { $tcp.Close() } catch {} }
    }
}

function Send-DotNetSmtpEmail($cfg, [string]$To, [string]$Cc, [string]$Subject, [string]$Body) {
    $fromAddr = ([string]$cfg.user).Trim()
    $toRaw = ([string]$To).Trim()
    $hostName = ([string]$cfg.host).Trim()
    $pw = ([string]$cfg.pass).Trim()
    if (-not $hostName) { throw "Please enter your SMTP Host (e.g. smtp.gmail.com)." }
    if (-not $fromAddr -or $fromAddr -notmatch '^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$') {
        throw "Please enter a valid Sender Email Address (e.g. bsquareandassociates@gmail.com) and click Save SMTP Settings."
    }
    if (-not $pw) { throw "Please enter your 16-character Google App Password and click Save SMTP Settings." }
    if (-not $toRaw) { throw "Recipient email address is empty. Enter a valid email address and try again." }

    $displayName = if ($cfg.fromName) { ([string]$cfg.fromName).Trim() } else { "B Square and Associates" }
    $toList = @()
    foreach ($addr in ($toRaw -split '[,;]+')) {
        $a = $addr.Trim()
        if ($a -and $a -match '^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$') { $toList += $a }
    }
    if ($toList.Count -eq 0) { throw "Recipient email address '$toRaw' is not valid." }

    $ccList = @()
    if ($Cc) {
        foreach ($addr in ($Cc -split '[,;]+')) {
            $a = $addr.Trim()
            if ($a -and ($toList -notcontains $a) -and ($ccList -notcontains $a) -and $a -match '^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$') { $ccList += $a }
        }
    }
    if ($cfg.ccSelf -and $fromAddr -and ($toList -notcontains $fromAddr) -and ($ccList -notcontains $fromAddr)) {
        $ccList += $fromAddr
    }

    $wantImplicit465 = ([int]$cfg.port -eq 465 -and [bool]$cfg.secure)
    if ($wantImplicit465) {
        try {
            Send-RawImplicitTlsSmtp $hostName 465 $fromAddr $pw $displayName $toList $ccList $Subject $Body
            return
        } catch {
            $rawMsg = Get-DeepExceptionMessage $_.Exception
            if ($hostName -match 'gmail' -and $rawMsg -match '5\.7\.0|5\.7\.8|535|Username and Password|BadCredentials') {
                throw "Gmail rejected login for '$fromAddr'. Double-check email spelling, turn ON 2-Step Verification, and use a 16-character Google App Password."
            }
            # Fall through to STARTTLS port 587 if port 465 was blocked by network/antivirus
        }
    }

    $sendPort = if ([int]$cfg.port -eq 465) { 587 } else { [int]$cfg.port }
    $smtp = New-Object System.Net.Mail.SmtpClient($hostName, $sendPort)
    $smtp.EnableSsl = $true
    $smtp.DeliveryMethod = [System.Net.Mail.SmtpDeliveryMethod]::Network
    $smtp.UseDefaultCredentials = $false
    $smtp.Credentials = New-Object System.Net.NetworkCredential($fromAddr, $pw)
    $smtp.Timeout = 15000
    $mail = New-Object System.Net.Mail.MailMessage
    $mail.From = New-Object System.Net.Mail.MailAddress($fromAddr, $displayName, [System.Text.Encoding]::UTF8)
    foreach ($a in $toList) { $mail.To.Add($a) }
    foreach ($a in $ccList) { try { $mail.CC.Add($a) } catch {} }
    $mail.Subject = $Subject
    $mail.SubjectEncoding = [System.Text.Encoding]::UTF8
    $mail.Body = $Body
    $mail.BodyEncoding = [System.Text.Encoding]::UTF8
    $mail.IsBodyHtml = $false
    try {
        [System.Net.ServicePointManager]::SecurityProtocol = [System.Net.ServicePointManager]::SecurityProtocol -bor [System.Net.SecurityProtocolType]::Tls12
        $smtp.Send($mail)
    } catch {
        $msg = Get-DeepExceptionMessage $_.Exception
        if ($hostName -match 'gmail' -and $msg -match '5\.7\.0|5\.7\.8|Authentication|535|Username and Password|secure') {
            throw "Gmail rejected login for '$fromAddr'. Double-check email spelling, turn ON 2-Step Verification, and use a 16-character Google App Password."
        }
        throw "Could not send email via $hostName (tried ports 465 & $sendPort): $msg"
    } finally {
        $mail.Dispose()
        $smtp.Dispose()
    }
}

$Listener = New-Object System.Net.HttpListener
$Listener.Prefixes.Add("http://localhost:$Port/")
try {
    $Listener.Start()
} catch {
    $Listener = New-Object System.Net.HttpListener
    $Listener.Prefixes.Add("http://127.0.0.1:$Port/")
    $Listener.Start()
}

try { Set-Content -Path (Join-Path $ScriptDir "server.pid") -Value "$PID" -Encoding ASCII } catch {}

Write-Host "B Square Native Windows Server running at http://localhost:$Port" -ForegroundColor Green

try {
    while ($Listener.IsListening) {
        $Context = $Listener.GetContext()
        $Req = $Context.Request
        $Res = $Context.Response
        try {
            $PathOnly = $Req.Url.AbsolutePath

            if ($Req.HttpMethod -eq "GET" -and $PathOnly -eq "/api/health") {
                $cfg = Get-FirebaseClientConfig
                $ver = Get-AppVersionInfo
                Send-Json $Res 200 @{
                    status            = "ok"
                    service           = "B Square Native Windows Server"
                    pid               = $PID
                    versionName       = $ver.versionName
                    versionCode       = $ver.versionCode
                    supportsZipUpload = $true
                    supportsAutoEmail = $true
                    startedAt         = $StartedAt
                    port              = $Port
                    host              = "127.0.0.1"
                    firebaseReady     = $cfg.ready
                    projectId         = $cfg.firebase.projectId
                    databaseId        = $cfg.databaseId
                    configSource      = $cfg.configSource
                }
                continue
            }

            if ($Req.HttpMethod -eq "GET" -and $PathOnly -eq "/api/client-config") {
                $cfg = Get-FirebaseClientConfig
                $cfg["appVersion"] = Get-AppVersionInfo
                $cfg["updateConfig"] = Get-UpdateConfigInfo
                Send-Json $Res 200 $cfg
                continue
            }

            if ($Req.HttpMethod -eq "GET" -and $PathOnly -eq "/api/updates/status") {
                Send-Json $Res 200 @{
                    ok      = $true
                    version = Get-AppVersionInfo
                    config  = Get-UpdateConfigInfo
                }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/updates/config") {
                if (-not (Test-AllowedLocalOrigin $Req.Headers["Origin"])) {
                    Send-Json $Res 403 @{ error = "Cross-origin requests are not allowed." }
                    continue
                }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") {
                    Send-Json $Res 400 @{ error = "Missing required client header." }
                    continue
                }
                $reader = New-Object System.IO.StreamReader($Req.InputStream, [System.Text.Encoding]::UTF8)
                $rawBody = $reader.ReadToEnd()
                $reader.Close()
                $parsed = if ($rawBody) { $rawBody | ConvertFrom-Json } else { @{} }
                $rawUrl = ([string]$parsed.manifestUrl).Trim()
                if ($rawUrl -match '^http://') {
                    Send-Json $Res 400 @{ error = "Use an HTTPS URL (https://...) or a local folder path." }
                    continue
                }
                $existing = Get-UpdateConfigInfo
                $saved = @{
                    manifestUrl   = Normalize-UpdateSource $rawUrl
                    autoUpdate    = [bool]($parsed.autoUpdate -ne $false)
                    lastCheckedAt = $existing.lastCheckedAt
                }
                ($saved | ConvertTo-Json -Depth 6) | Set-Content -Path $UpdateConfigFile -Encoding UTF8
                Send-Json $Res 200 @{ ok = $true; config = $saved }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/updates/check") {
                if (-not (Test-AllowedLocalOrigin $Req.Headers["Origin"])) {
                    Send-Json $Res 403 @{ error = "Cross-origin requests are not allowed." }
                    continue
                }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") {
                    Send-Json $Res 400 @{ error = "Missing required client header." }
                    continue
                }
                if (-not (Test-Path $UpdaterScript)) {
                    Send-Json $Res 404 @{ ok = $false; error = "Updater script Update-BSquare-Windows.ps1 was not found." }
                    continue
                }
                try {
                    $reader = New-Object System.IO.StreamReader($Req.InputStream, [System.Text.Encoding]::UTF8)
                    $rawBody = $reader.ReadToEnd()
                    $reader.Close()
                    $parsed = if ($rawBody) { $rawBody | ConvertFrom-Json } else { $null }
                    $overrideUrl = if ($parsed -and $parsed.manifestUrl) { ([string]$parsed.manifestUrl).Trim() } else { "" }
                    $argList = @("-NoProfile", "-ExecutionPolicy", "Bypass", "-File", $UpdaterScript, "-CheckOnly", "-Port", "$Port")
                    if ($overrideUrl) {
                        $argList += @("-ManifestUrl", $overrideUrl)
                    }
                    $out = & powershell.exe @argList | Out-String
                    $checkObj = $out.Trim() | ConvertFrom-Json
                    if ($checkObj.ok) {
                        Send-Json $Res 200 $checkObj
                    } else {
                        Send-Json $Res 400 $checkObj
                    }
                } catch {
                    Send-Json $Res 400 @{ ok = $false; error = $_.Exception.Message }
                }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/updates/apply") {
                if (-not (Test-AllowedLocalOrigin $Req.Headers["Origin"])) {
                    Send-Json $Res 403 @{ error = "Cross-origin requests are not allowed." }
                    continue
                }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") {
                    Send-Json $Res 400 @{ error = "Missing required client header." }
                    continue
                }
                if (-not (Test-Path $UpdaterScript)) {
                    Send-Json $Res 404 @{ error = "Updater script Update-BSquare-Windows.ps1 was not found." }
                    continue
                }
                $reader = New-Object System.IO.StreamReader($Req.InputStream, [System.Text.Encoding]::UTF8)
                $rawBody = $reader.ReadToEnd()
                $reader.Close()
                $parsed = if ($rawBody) { $rawBody | ConvertFrom-Json } else { $null }
                $zipPath = if ($parsed -and $parsed.zipPath) { ([string]$parsed.zipPath).Trim() } else { "" }
                $psArgs = @("-NoProfile", "-ExecutionPolicy", "Bypass", "-File", $UpdaterScript, "-Port", "$Port")
                if ($zipPath) {
                    if (-not ($zipPath.ToLowerInvariant().EndsWith(".zip")) -or -not (Test-Path $zipPath -PathType Leaf)) {
                        Send-Json $Res 400 @{ error = "Selected update ZIP package could not be found on this PC." }
                        continue
                    }
                    $psArgs += @("-ZipPath", $zipPath)
                } else {
                    $psArgs += "-ApplyFromConfig"
                }
                Start-Process -FilePath "powershell.exe" -ArgumentList $psArgs -WorkingDirectory $ScriptDir -WindowStyle Hidden
                Send-Json $Res 200 @{
                    ok      = $true
                    message = "Installing update in the background. B Square Desktop will relaunch automatically in a few seconds."
                }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/updates/upload-zip") {
                if (-not (Test-AllowedLocalOrigin $Req.Headers["Origin"])) {
                    Send-Json $Res 403 @{ error = "Cross-origin requests are not allowed." }
                    continue
                }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") {
                    Send-Json $Res 400 @{ error = "Missing required client header." }
                    continue
                }
                if (-not (Test-Path $UpdaterScript)) {
                    Send-Json $Res 404 @{ error = "Updater script Update-BSquare-Windows.ps1 was not found." }
                    continue
                }
                if ($Req.ContentLength64 -gt 62914560) {
                    Send-Json $Res 413 @{ error = "Update ZIP exceeds the 60 MB limit." }
                    continue
                }
                try {
                    $ms = New-Object System.IO.MemoryStream
                    $Req.InputStream.CopyTo($ms)
                    $bytes = $ms.ToArray()
                    $ms.Dispose()
                    if ($bytes.Length -lt 22 -or $bytes[0] -ne 0x50 -or $bytes[1] -ne 0x4B -or $bytes[2] -ne 0x03 -or $bytes[3] -ne 0x04) {
                        Send-Json $Res 400 @{ error = "Please select a valid .zip update package (BSquare-Windows-App.zip)." }
                        continue
                    }
                    $tempZip = Join-Path ([System.IO.Path]::GetTempPath()) ("bsquare-upload-" + [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() + ".zip")
                    [System.IO.File]::WriteAllBytes($tempZip, $bytes)
                    Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoProfile", "-ExecutionPolicy", "Bypass", "-File", $UpdaterScript, "-ZipPath", $tempZip, "-Port", "$Port") -WorkingDirectory $ScriptDir -WindowStyle Hidden
                    Send-Json $Res 200 @{
                        ok      = $true
                        message = "Installing update from your ZIP package. B Square Desktop will relaunch automatically in a few seconds."
                    }
                } catch {
                    Send-Json $Res 500 @{ error = $_.Exception.Message }
                }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/export-backup") {
                $origin = $Req.Headers["Origin"]
                if (-not (Test-AllowedLocalOrigin $origin)) {
                    Send-Json $Res 403 @{ error = "Cross-origin backup requests are not allowed." }
                    continue
                }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") {
                    Send-Json $Res 400 @{ error = "Missing required client header." }
                    continue
                }
                if ($Req.ContentLength64 -gt 5242880) {
                    Send-Json $Res 413 @{ error = "Backup payload exceeds 5 MB limit." }
                    continue
                }
                $reader = New-Object System.IO.StreamReader($Req.InputStream, [System.Text.Encoding]::UTF8)
                $rawBody = $reader.ReadToEnd()
                $reader.Close()
                if ([System.Text.Encoding]::UTF8.GetByteCount($rawBody) -gt 5242880) {
                    Send-Json $Res 413 @{ error = "Backup payload exceeds 5 MB limit." }
                    continue
                }
                $parsed = $rawBody | ConvertFrom-Json
                if (-not (Test-Path $BackupsDir)) {
                    New-Item -ItemType Directory -Path $BackupsDir -Force | Out-Null
                }
                $stamp = (Get-Date).ToString("yyyyMMdd-HHmmss")
                $fileName = "bsquare-backup-$stamp.json"
                $targetPath = [System.IO.Path]::GetFullPath((Join-Path $BackupsDir $fileName))
                $prefix = $BackupsDir.TrimEnd('\') + '\'
                if (-not $targetPath.StartsWith($prefix, [System.StringComparison]::OrdinalIgnoreCase)) {
                    Send-Json $Res 400 @{ error = "Invalid backup path." }
                    continue
                }
                $wrapped = @{
                    app        = "B Square and Associates - Windows Connected Server Backup"
                    exportedAt = (Get-Date).ToUniversalTime().ToString("o")
                    data       = $parsed
                }
                ($wrapped | ConvertTo-Json -Depth 15) | Set-Content -Path $targetPath -Encoding UTF8
                Send-Json $Res 200 @{
                    ok       = $true
                    fileName = $fileName
                    folder   = "backups"
                    savedAt  = (Get-Date).ToUniversalTime().ToString("o")
                }
                continue
            }

            if ($Req.HttpMethod -eq "GET" -and $PathOnly -eq "/api/reminders/smtp-status") {
                $cfg = Get-SmtpConfigRaw
                $logs = @(Get-ReminderLogs)
                if ($logs.Count -gt 60) { $logs = $logs[0..59] }
                Send-Json $Res 200 @{ ok = $true; smtp = (Get-PublicSmtpConfig $cfg); logs = $logs }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/reminders/smtp-config") {
                if (-not (Test-AllowedLocalOrigin $Req.Headers["Origin"])) { Send-Json $Res 403 @{ error = "Cross-origin requests are not allowed." }; continue }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") { Send-Json $Res 400 @{ error = "Missing required client header." }; continue }
                $reader = New-Object System.IO.StreamReader($Req.InputStream, [System.Text.Encoding]::UTF8)
                $parsed = ($reader.ReadToEnd() | ConvertFrom-Json); $reader.Close()
                $cur = Get-SmtpConfigRaw
                $pw = if ($parsed.clearPassword -eq $true) { "" } elseif ($parsed.pass) { ([string]$parsed.pass).Replace(" ", "") } else { [string]$cur.pass }
                $next = @{
                    enabled         = [bool]($parsed.enabled)
                    autoSendDaily   = [bool]($parsed.autoSendDaily)
                    dailyHour       = [Math]::Min(23, [Math]::Max(0, [int]$parsed.dailyHour))
                    host            = if ($parsed.host) { ([string]$parsed.host).Trim() } else { [string]$cur.host }
                    port            = if ($parsed.port) { [int]$parsed.port } else { [int]$cur.port }
                    secure          = if ($null -ne $parsed.secure) { [bool]$parsed.secure } else { [bool]$cur.secure }
                    user            = if ($null -ne $parsed.user) { ([string]$parsed.user).Trim() } else { [string]$cur.user }
                    pass            = $pw
                    fromName        = if ($parsed.fromName) { ([string]$parsed.fromName).Trim() } else { [string]$cur.fromName }
                    ccSelf          = if ($null -ne $parsed.ccSelf) { [bool]$parsed.ccSelf } else { [bool]$cur.ccSelf }
                    lastAutoRunDate = if ($parsed.lastAutoRunDate) { [string]$parsed.lastAutoRunDate } else { [string]$cur.lastAutoRunDate }
                    updatedAt       = (Get-Date).ToUniversalTime().ToString("o")
                }
                if (($next.enabled -or $next.pass) -and (-not $next.user -or $next.user -notmatch '^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$')) {
                    Send-Json $Res 400 @{ ok = $false; error = "Please enter a valid Sender Email Address (e.g. bsquareandassociates@gmail.com)." }; continue
                }
                if ($next.enabled -and (-not $next.host -or -not $next.pass)) {
                    Send-Json $Res 400 @{ ok = $false; error = "SMTP host, sender email, and 16-character App Password are required." }; continue
                }
                ($next | ConvertTo-Json -Depth 6) | Set-Content -Path $SmtpConfigFile -Encoding UTF8
                Send-Json $Res 200 @{ ok = $true; smtp = (Get-PublicSmtpConfig $next) }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/reminders/smtp-test") {
                if (-not (Test-AllowedLocalOrigin $Req.Headers["Origin"])) { Send-Json $Res 403 @{ error = "Cross-origin requests are not allowed." }; continue }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") { Send-Json $Res 400 @{ error = "Missing required client header." }; continue }
                $cfg = Get-SmtpConfigRaw
                $reader = New-Object System.IO.StreamReader($Req.InputStream, [System.Text.Encoding]::UTF8)
                $raw = $reader.ReadToEnd(); $reader.Close()
                $parsed = if ($raw) { $raw | ConvertFrom-Json } else { $null }
                if ($parsed) {
                    if ($parsed.host) { $cfg.host = ([string]$parsed.host).Trim() }
                    if ($parsed.port) { $cfg.port = [int]$parsed.port }
                    if ($null -ne $parsed.secure) { $cfg.secure = [bool]$parsed.secure }
                    if ($parsed.user) { $cfg.user = ([string]$parsed.user).Trim() }
                    if ($parsed.pass) { $cfg.pass = ([string]$parsed.pass).Replace(" ", "") }
                    if ($parsed.fromName) { $cfg.fromName = ([string]$parsed.fromName).Trim() }
                }
                $target = if ($parsed -and $parsed.to) { ([string]$parsed.to).Trim() } else { ([string]$cfg.user).Trim() }
                try {
                    if (-not $cfg.user) { throw "Please enter your Sender Email Address (e.g. bsquareandassociates@gmail.com) and click Save SMTP Settings." }
                    if (-not $target) { throw "Please enter a valid recipient email address for the test email." }
                    Send-DotNetSmtpEmail $cfg $target "" "B Square Desktop - Test Payment Reminder Email" "Your SMTP configuration is working and ready to send automatic payment reminders."
                    $logs = Add-ReminderLog "EMAIL" "TEST" "TEST" "Self Test" $target "AUTO" "SENT" ""
                    Send-Json $Res 200 @{ ok = $true; message = "Test email sent successfully to $target!"; logs = $logs }
                } catch {
                    $logs = Add-ReminderLog "EMAIL" "TEST" "TEST" "Self Test" $target "AUTO" "FAILED" $_.Exception.Message
                    Send-Json $Res 400 @{ ok = $false; error = $_.Exception.Message; logs = $logs }
                }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/reminders/send-email") {
                if (-not (Test-AllowedLocalOrigin $Req.Headers["Origin"])) { Send-Json $Res 403 @{ error = "Cross-origin requests are not allowed." }; continue }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") { Send-Json $Res 400 @{ error = "Missing required client header." }; continue }
                $cfg = Get-SmtpConfigRaw
                $reader = New-Object System.IO.StreamReader($Req.InputStream, [System.Text.Encoding]::UTF8)
                $parsed = ($reader.ReadToEnd() | ConvertFrom-Json); $reader.Close()
                $to = ([string]$parsed.to).Trim()
                $mode = if ($parsed.isAuto) { "AUTO" } else { "MANUAL" }
                try {
                    if (-not $cfg.enabled -or -not $cfg.user -or -not $cfg.pass) { throw "Configure SMTP (Gmail App Password) in the Reminders tab first." }
                    Send-DotNetSmtpEmail $cfg $to ([string]$parsed.cc) ([string]$parsed.subject) ([string]$parsed.text)
                    $logs = Add-ReminderLog "EMAIL" $mode ([string]$parsed.invoiceNumber) ([string]$parsed.clientName) $to ([string]$parsed.tone) "SENT" ""
                    if ($parsed.markAutoRunDate) {
                        $cfg.lastAutoRunDate = [string]$parsed.markAutoRunDate
                        ($cfg | ConvertTo-Json -Depth 6) | Set-Content -Path $SmtpConfigFile -Encoding UTF8
                    }
                    Send-Json $Res 200 @{ ok = $true; smtp = (Get-PublicSmtpConfig $cfg); logs = $logs }
                } catch {
                    $logs = Add-ReminderLog "EMAIL" $mode ([string]$parsed.invoiceNumber) ([string]$parsed.clientName) $to ([string]$parsed.tone) "FAILED" $_.Exception.Message
                    Send-Json $Res 400 @{ ok = $false; error = $_.Exception.Message; logs = $logs }
                }
                continue
            }

            if ($Req.HttpMethod -eq "POST" -and $PathOnly -eq "/api/reminders/log") {
                if (-not (Test-AllowedLocalOrigin $Req.Headers["Origin"])) { Send-Json $Res 403 @{ error = "Cross-origin requests are not allowed." }; continue }
                if ($Req.Headers["X-Requested-With"] -ne "BSquareDesktop") { Send-Json $Res 400 @{ error = "Missing required client header." }; continue }
                $reader = New-Object System.IO.StreamReader($Req.InputStream, [System.Text.Encoding]::UTF8)
                $parsed = ($reader.ReadToEnd() | ConvertFrom-Json); $reader.Close()
                $logs = Add-ReminderLog ([string]$parsed.channel) ([string]$parsed.mode) ([string]$parsed.invoiceNumber) ([string]$parsed.clientName) ([string]$parsed.recipient) ([string]$parsed.tone) ([string]$parsed.status) ([string]$parsed.error)
                Send-Json $Res 200 @{ ok = $true; logs = $logs }
                continue
            }

            if ($Req.HttpMethod -ne "GET" -and $Req.HttpMethod -ne "HEAD") {
                Send-Json $Res 405 @{ error = "Method Not Allowed" }
                continue
            }

            $decoded = [System.Uri]::UnescapeDataString($PathOnly)
            $rel = if ($decoded -eq "/") { "index.html" } else { $decoded.TrimStart("/") }
            $candidate = [System.IO.Path]::GetFullPath((Join-Path $PublicDir $rel))
            $pubPrefix = $PublicDir.TrimEnd('\') + '\'
            if ($candidate -ne $PublicDir -and -not $candidate.StartsWith($pubPrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
                $Res.StatusCode = 403
                $Res.OutputStream.Close()
                continue
            }

            if (-not (Test-Path $candidate -PathType Leaf)) {
                if (-not [System.IO.Path]::GetExtension($rel)) {
                    $candidate = Join-Path $PublicDir "index.html"
                } else {
                    $Res.StatusCode = 404
                    $Res.OutputStream.Close()
                    continue
                }
            }

            $ext = [System.IO.Path]::GetExtension($candidate).ToLowerInvariant()
            $ctype = if ($MimeTypes.ContainsKey($ext)) { $MimeTypes[$ext] } else { "application/octet-stream" }
            Set-SecurityHeaders $Res
            $Res.StatusCode = 200
            $Res.ContentType = $ctype
            $Res.Headers["Cache-Control"] = if ($ext -eq ".html") { "no-cache" } else { "public, max-age=300" }
            $fileBytes = [System.IO.File]::ReadAllBytes($candidate)
            $Res.ContentLength64 = $fileBytes.Length
            if ($Req.HttpMethod -eq "GET") {
                $Res.OutputStream.Write($fileBytes, 0, $fileBytes.Length)
            }
            $Res.OutputStream.Close()
        } catch {
            try {
                $Res.StatusCode = 500
                $Res.OutputStream.Close()
            } catch {}
        }
    }
} finally {
    $Listener.Stop()
    $Listener.Close()
}
