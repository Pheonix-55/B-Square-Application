#!/usr/bin/env node
/**
 * B Square and Associates — Windows Connected Server Support Application
 * Zero-dependency local Node.js server providing a native-style Windows desktop console
 * synchronized in real time with the B Square Android app via Firebase Firestore.
 */

import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import { spawn, execFile } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import {
  appendReminderLog,
  readReminderLog,
  readSmtpConfig,
  saveSmtpConfig,
  sendSmtpEmail,
  toPublicSmtpConfig,
} from './smtp-mailer.mjs';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PUBLIC_DIR = path.resolve(__dirname, 'public');
const BACKUPS_DIR = path.resolve(__dirname, 'backups');
const REPO_ROOT = path.resolve(__dirname, '..');
const VERSION_FILE = path.resolve(__dirname, 'version.json');
const UPDATE_CONFIG_FILE = path.resolve(__dirname, 'update-config.json');
const UPDATER_SCRIPT = path.resolve(__dirname, 'Update-BSquare-Windows.ps1');

const args = process.argv.slice(2);
const portArg = args.find((a) => a.startsWith('--port='))?.split('=')[1];
const PORT = Math.min(65535, Math.max(1024, Number(portArg || process.env.PORT || 4800) || 4800));
const ALLOW_LAN = args.includes('--lan') || process.env.ALLOW_LAN === 'true';
const HOST = ALLOW_LAN ? '0.0.0.0' : '127.0.0.1';
const STARTED_AT = new Date().toISOString();

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
};

function parseDotEnvFile(filePath) {
  const result = {};
  if (!fs.existsSync(filePath)) return result;
  try {
    const raw = fs.readFileSync(filePath, 'utf8');
    for (const line of raw.split(/\r?\n/)) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith('#')) continue;
      const eq = trimmed.indexOf('=');
      if (eq <= 0) continue;
      const key = trimmed.slice(0, eq).trim();
      let val = trimmed.slice(eq + 1).trim();
      if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
        val = val.slice(1, -1);
      }
      result[key] = val;
    }
  } catch {
    // Ignore unreadable optional .env
  }
  return result;
}

function loadFirebaseClientConfig() {
  const localEnv = parseDotEnvFile(path.resolve(__dirname, '.env'));
  const getEnv = (k) => (process.env[k] || localEnv[k] || '').trim();

  let projectId = getEnv('FIREBASE_PROJECT_ID');
  let apiKey = getEnv('FIREBASE_API_KEY');
  let storageBucket = getEnv('FIREBASE_STORAGE_BUCKET');
  let messagingSenderId = getEnv('FIREBASE_MESSAGING_SENDER_ID');
  let appId = getEnv('FIREBASE_APP_ID');
  let authDomain = getEnv('FIREBASE_AUTH_DOMAIN');
  let databaseId = getEnv('FIREBASE_DATABASE_ID');
  let configSource = 'environment';

  // Auto-discover from companion firebase-web-config.json if present
  const webConfigPath = path.resolve(__dirname, 'firebase-web-config.json');
  if (fs.existsSync(webConfigPath)) {
    try {
      const cfg = JSON.parse(fs.readFileSync(webConfigPath, 'utf8'));
      projectId = projectId || cfg.projectId || '';
      apiKey = apiKey || cfg.apiKey || '';
      storageBucket = storageBucket || cfg.storageBucket || '';
      messagingSenderId = messagingSenderId || cfg.messagingSenderId || '';
      appId = appId || cfg.appId || '';
      authDomain = authDomain || cfg.authDomain || '';
      databaseId = databaseId || cfg.databaseId || '';
      configSource = 'firebase-web-config.json';
    } catch {
      // Fall through to Android project config
    }
  }

  // Auto-discover from bundled ./config/ (standalone Windows package) or sibling Android project
  const googleServicesCandidates = [
    path.resolve(__dirname, 'config', 'google-services.json'),
    path.resolve(REPO_ROOT, 'app', 'google-services.json'),
  ];
  for (const googleServicesPath of googleServicesCandidates) {
    if ((!apiKey || !projectId) && fs.existsSync(googleServicesPath)) {
      try {
        const gs = JSON.parse(fs.readFileSync(googleServicesPath, 'utf8'));
        const info = gs.project_info || {};
        const firstClient = Array.isArray(gs.client) ? gs.client[0] : null;
        projectId = projectId || info.project_id || '';
        storageBucket = storageBucket || info.storage_bucket || '';
        messagingSenderId = messagingSenderId || info.project_number || '';
        if (firstClient) {
          apiKey = apiKey || firstClient.api_key?.[0]?.current_key || '';
          appId = appId || firstClient.client_info?.mobilesdk_app_id || '';
        }
        configSource = googleServicesPath.includes('windows-companion') || googleServicesPath.startsWith(__dirname)
          ? 'bundled-windows-config'
          : 'android-project-sync';
      } catch {
        // Ignore parse errors
      }
    }
  }

  const appletXmlCandidates = [
    path.resolve(__dirname, 'config', 'firebase_applet_config.xml'),
    path.resolve(REPO_ROOT, 'app', 'src', 'main', 'res', 'values', 'firebase_applet_config.xml'),
  ];
  for (const appletXmlPath of appletXmlCandidates) {
    if (!databaseId && fs.existsSync(appletXmlPath)) {
      try {
        const xml = fs.readFileSync(appletXmlPath, 'utf8');
        const match = xml.match(/name="firestore_database_id"[^>]*>([^<]+)</);
        if (match && match[1]) {
          databaseId = match[1].trim();
        }
      } catch {
        // Ignore XML read error
      }
    }
  }

  if (!authDomain && projectId) {
    authDomain = `${projectId}.firebaseapp.com`;
  }

  const ready = Boolean(apiKey && projectId && databaseId);
  return {
    ready,
    configSource,
    firebase: {
      apiKey,
      authDomain,
      projectId,
      storageBucket,
      messagingSenderId,
      appId,
    },
    databaseId,
    superAdminEmail: 'balathegreat5599@gmail.com',
    supportEmail: 'bsquareandassociates@gmail.com',
    defaultSignatory: 'Balamuruga B',
  };
}

function getLanUrls() {
  if (!ALLOW_LAN) return [];
  const urls = [];
  const ifaces = os.networkInterfaces();
  for (const list of Object.values(ifaces)) {
    for (const addr of list || []) {
      if (addr.family === 'IPv4' && !addr.internal) {
        urls.push(`http://${addr.address}:${PORT}`);
      }
    }
  }
  return urls;
}

function isAllowedLocalOrigin(origin) {
  if (!origin) return true;
  try {
    const parsed = new URL(origin);
    const host = parsed.hostname.toLowerCase();
    if (host === 'localhost' || host === '127.0.0.1') return true;
    if (ALLOW_LAN) {
      const lanHosts = getLanUrls().map((u) => new URL(u).hostname);
      return lanHosts.includes(host);
    }
    return false;
  } catch {
    return false;
  }
}

function setSecurityHeaders(res) {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
  res.setHeader(
    'Content-Security-Policy',
    [
      "default-src 'self'",
      "script-src 'self' https://www.gstatic.com https://apis.google.com",
      "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
      "font-src 'self' https://fonts.gstatic.com",
      "img-src 'self' data: https://lh3.googleusercontent.com https://*.googleusercontent.com",
      "connect-src 'self' https://*.googleapis.com https://*.firebaseio.com https://*.firebaseapp.com https://securetoken.googleapis.com https://identitytoolkit.googleapis.com wss://*.firebaseio.com",
      "frame-src 'self' https://*.firebaseapp.com https://accounts.google.com https://apis.google.com",
    ].join('; ')
  );
}

function sendJson(res, statusCode, payload) {
  setSecurityHeaders(res);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
  });
  res.end(JSON.stringify(payload));
}

function handleSaveBackup(req, res) {
  const origin = req.headers.origin;
  if (!isAllowedLocalOrigin(origin)) {
    return sendJson(res, 403, { error: 'Cross-origin backup requests are not allowed.' });
  }
  if (req.headers['x-requested-with'] !== 'BSquareDesktop') {
    return sendJson(res, 400, { error: 'Missing required client header.' });
  }

  const MAX_BYTES = 5 * 1024 * 1024; // 5 MB limit
  const chunks = [];
  let totalBytes = 0;
  let aborted = false;

  req.on('data', (chunk) => {
    totalBytes += chunk.length;
    if (totalBytes > MAX_BYTES) {
      aborted = true;
      sendJson(res, 413, { error: 'Backup payload exceeds 5 MB limit.' });
      req.destroy();
      return;
    }
    chunks.push(chunk);
  });

  req.on('end', () => {
    if (aborted) return;
    try {
      const raw = Buffer.concat(chunks).toString('utf8');
      const parsed = JSON.parse(raw);
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
        return sendJson(res, 400, { error: 'Invalid backup JSON object.' });
      }
      fs.mkdirSync(BACKUPS_DIR, { recursive: true });
      const now = new Date();
      const stamp = [
        now.getFullYear(),
        String(now.getMonth() + 1).padStart(2, '0'),
        String(now.getDate()).padStart(2, '0'),
        '-',
        String(now.getHours()).padStart(2, '0'),
        String(now.getMinutes()).padStart(2, '0'),
        String(now.getSeconds()).padStart(2, '0'),
      ].join('');
      const fileName = `bsquare-backup-${stamp}.json`;
      const targetPath = path.resolve(BACKUPS_DIR, fileName);
      if (!targetPath.startsWith(BACKUPS_DIR + path.sep)) {
        return sendJson(res, 400, { error: 'Invalid backup destination path.' });
      }
      const wrapped = {
        app: 'B Square and Associates — Windows Connected Server Backup',
        exportedAt: now.toISOString(),
        data: parsed,
      };
      fs.writeFileSync(targetPath, JSON.stringify(wrapped, null, 2), 'utf8');
      return sendJson(res, 200, {
        ok: true,
        fileName,
        folder: 'windows-companion/backups',
        savedAt: now.toISOString(),
      });
    } catch {
      return sendJson(res, 400, { error: 'Unable to parse or save backup JSON.' });
    }
  });
}

function readAppVersion() {
  const fallback = { versionName: '1.0.0', versionCode: 1, releasedAt: '', releaseNotes: '' };
  for (const candidate of [VERSION_FILE, path.resolve(REPO_ROOT, 'app-release.json')]) {
    if (fs.existsSync(candidate)) {
      try {
        const parsed = JSON.parse(fs.readFileSync(candidate, 'utf8'));
        return {
          versionName: String(parsed.versionName || '1.0.0'),
          versionCode: Number(parsed.versionCode || 1),
          releasedAt: String(parsed.releasedAt || ''),
          releaseNotes: String(parsed.releaseNotes || ''),
        };
      } catch {
        // try next
      }
    }
  }
  return fallback;
}

function readUpdateConfig() {
  const defaults = { manifestUrl: '', autoUpdate: true, lastCheckedAt: '' };
  if (!fs.existsSync(UPDATE_CONFIG_FILE)) return defaults;
  try {
    const parsed = JSON.parse(fs.readFileSync(UPDATE_CONFIG_FILE, 'utf8'));
    return {
      manifestUrl: String(parsed.manifestUrl || '').trim(),
      autoUpdate: parsed.autoUpdate !== false,
      lastCheckedAt: String(parsed.lastCheckedAt || ''),
    };
  } catch {
    return defaults;
  }
}

function normalizeUpdateSource(raw) {
  const v = String(raw || '').trim();
  if (!v) return '';
  const ghRoot = v.match(/^https:\/\/github\.com\/([^/]+)\/([^/]+?)(?:\.git)?\/?$/i);
  if (ghRoot) {
    return `https://raw.githubusercontent.com/${ghRoot[1]}/${ghRoot[2]}/main/windows-app/release-manifest.json`;
  }
  const ghBranch = v.match(/^https:\/\/github\.com\/([^/]+)\/([^/]+)\/tree\/([^/]+)\/?$/i);
  if (ghBranch) {
    return `https://raw.githubusercontent.com/${ghBranch[1]}/${ghBranch[2]}/${ghBranch[3]}/windows-app/release-manifest.json`;
  }
  return v;
}

function writeUpdateConfig(next) {
  const merged = {
    manifestUrl: String(next.manifestUrl || '').trim(),
    autoUpdate: next.autoUpdate !== false,
    lastCheckedAt: String(next.lastCheckedAt || ''),
  };
  fs.writeFileSync(UPDATE_CONFIG_FILE, JSON.stringify(merged, null, 2) + '\n', 'utf8');
  return merged;
}

function readJsonBody(req, res, maxBytes, onParsed) {
  const chunks = [];
  let totalBytes = 0;
  let aborted = false;
  req.on('data', (chunk) => {
    totalBytes += chunk.length;
    if (totalBytes > maxBytes) {
      aborted = true;
      sendJson(res, 413, { error: 'Request payload too large.' });
      req.destroy();
      return;
    }
    chunks.push(chunk);
  });
  req.on('end', () => {
    if (aborted) return;
    try {
      const raw = Buffer.concat(chunks).toString('utf8').trim();
      const parsed = raw ? JSON.parse(raw) : {};
      onParsed(parsed);
    } catch {
      sendJson(res, 400, { error: 'Invalid JSON request body.' });
    }
  });
}

function guardLocalMutation(req, res) {
  if (!isAllowedLocalOrigin(req.headers.origin)) {
    sendJson(res, 403, { error: 'Cross-origin requests are not allowed.' });
    return false;
  }
  if (req.headers['x-requested-with'] !== 'BSquareDesktop') {
    sendJson(res, 400, { error: 'Missing required client header.' });
    return false;
  }
  return true;
}

async function fetchManifestFromSource(source) {
  const normalized = normalizeUpdateSource(source);
  if (!normalized) {
    throw new Error('Set your GitHub repository URL or local update folder first.');
  }
  if (/^http:\/\//i.test(normalized)) {
    throw new Error('Insecure HTTP update URLs are blocked. Use an HTTPS URL or local folder.');
  }
  if (/^https:\/\//i.test(normalized)) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 12000);
    try {
      const resp = await fetch(normalized, {
        cache: 'no-store',
        signal: controller.signal,
        headers: { 'Cache-Control': 'no-cache' },
      });
      if (!resp.ok) throw new Error(`Update server returned HTTP ${resp.status}.`);
      const manifest = await resp.json();
      return { manifest, resolvedSource: normalized };
    } finally {
      clearTimeout(timer);
    }
  }
  if (fs.existsSync(normalized)) {
    const stat = fs.statSync(normalized);
    if (stat.isDirectory()) {
      const c1 = path.join(normalized, 'release-manifest.json');
      const c2 = path.join(normalized, 'windows-app', 'release-manifest.json');
      const found = fs.existsSync(c1) ? c1 : (fs.existsSync(c2) ? c2 : null);
      if (!found) throw new Error('Could not find release-manifest.json inside that folder.');
      return { manifest: JSON.parse(fs.readFileSync(found, 'utf8')), resolvedSource: normalized };
    }
    if (normalized.toLowerCase().endsWith('.json')) {
      return { manifest: JSON.parse(fs.readFileSync(normalized, 'utf8')), resolvedSource: normalized };
    }
    if (normalized.toLowerCase().endsWith('.zip')) {
      const cur = readAppVersion();
      return {
        manifest: {
          versionName: 'Local Update Package',
          versionCode: cur.versionCode + 1,
          releasedAt: stat.mtime.toISOString(),
          releaseNotes: `Local package: ${path.basename(normalized)}`,
          downloadUrl: normalized,
          sha256: '',
        },
        resolvedSource: normalized,
      };
    }
  }
  throw new Error('Update source must be an HTTPS URL (e.g. your GitHub repo) or an existing local folder/zip.');
}

function handleSaveUpdateConfig(req, res) {
  if (!guardLocalMutation(req, res)) return;
  readJsonBody(req, res, 32 * 1024, (body) => {
    const rawUrl = String(body.manifestUrl || '').trim();
    if (/^http:\/\//i.test(rawUrl)) {
      return sendJson(res, 400, { error: 'Use an HTTPS URL (https://...) or a local folder path.' });
    }
    const existing = readUpdateConfig();
    const saved = writeUpdateConfig({
      manifestUrl: normalizeUpdateSource(rawUrl),
      autoUpdate: body.autoUpdate !== false,
      lastCheckedAt: existing.lastCheckedAt,
    });
    return sendJson(res, 200, { ok: true, config: saved });
  });
}

function runLocalPowershellUpdateCheck() {
  return new Promise((resolve) => {
    const current = readAppVersion();
    const nowIso = new Date().toISOString();
    const fallback = {
      ok: true,
      updateAvailable: false,
      scannedLocal: true,
      currentVersionName: current.versionName,
      currentVersionCode: current.versionCode,
      latestVersionName: current.versionName,
      latestVersionCode: current.versionCode,
      releasedAt: current.releasedAt,
      releaseNotes: '',
      detectedZipPath: '',
      sourceLabel: 'Downloads & Desktop Scan',
      checkedAt: nowIso,
      message: `You are running v${current.versionName} (Build ${current.versionCode}). No newer package was found in Downloads. Use "Install from ZIP File" or add a GitHub repo for automatic cloud updates.`,
    };

    if (process.platform !== 'win32' || !fs.existsSync(UPDATER_SCRIPT)) {
      return resolve(fallback);
    }

    execFile(
      'powershell.exe',
      ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', UPDATER_SCRIPT, '-CheckOnly', '-Port', String(PORT)],
      { cwd: __dirname, timeout: 15000, maxBuffer: 1024 * 1024 },
      (err, stdout) => {
        if (err || !stdout) return resolve(fallback);
        try {
          const parsed = JSON.parse(String(stdout).trim());
          return resolve(parsed && typeof parsed === 'object' ? parsed : fallback);
        } catch {
          return resolve(fallback);
        }
      }
    );
  });
}

function handleCheckUpdate(req, res) {
  if (!guardLocalMutation(req, res)) return;
  readJsonBody(req, res, 32 * 1024, async (body) => {
    try {
      const current = readAppVersion();
      const cfg = readUpdateConfig();
      const target = String(body.manifestUrl || cfg.manifestUrl || '').trim();
      if (!target) {
        const localResult = await runLocalPowershellUpdateCheck();
        return sendJson(res, 200, localResult);
      }
      const { manifest, resolvedSource } = await fetchManifestFromSource(target);
      const latestCode = Number(manifest.versionCode || 0);
      const latestName = String(manifest.versionName || '');
      const nowIso = new Date().toISOString();
      writeUpdateConfig({ ...cfg, lastCheckedAt: nowIso });
      return sendJson(res, 200, {
        ok: true,
        updateAvailable: latestCode > current.versionCode,
        scannedLocal: !/^https:\/\//i.test(resolvedSource),
        currentVersionName: current.versionName,
        currentVersionCode: current.versionCode,
        latestVersionName: latestName,
        latestVersionCode: latestCode,
        releasedAt: String(manifest.releasedAt || ''),
        releaseNotes: String(manifest.releaseNotes || ''),
        sha256: String(manifest.sha256 || ''),
        manifestUrl: resolvedSource,
        sourceLabel: /^https:\/\//i.test(resolvedSource) ? 'Cloud Release Feed' : 'Configured Local Source',
        checkedAt: nowIso,
      });
    } catch (err) {
      return sendJson(res, 400, { ok: false, error: err?.message || 'Unable to check for updates.' });
    }
  });
}

function handleApplyUpdate(req, res) {
  if (!guardLocalMutation(req, res)) return;
  if (!fs.existsSync(UPDATER_SCRIPT)) {
    return sendJson(res, 404, { error: 'Updater script Update-BSquare-Windows.ps1 was not found.' });
  }
  readJsonBody(req, res, 32 * 1024, (body) => {
    const zipPath = String(body.zipPath || '').trim();
    const psArgs = ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', UPDATER_SCRIPT, '-Port', String(PORT)];
    if (zipPath) {
      if (!zipPath.toLowerCase().endsWith('.zip') || !fs.existsSync(zipPath)) {
        return sendJson(res, 400, { error: 'Selected update ZIP package could not be found on this PC.' });
      }
      psArgs.push('-ZipPath', zipPath);
    } else {
      psArgs.push('-ApplyFromConfig');
    }
    try {
      const child = spawn('powershell.exe', psArgs, { cwd: __dirname, detached: true, stdio: 'ignore' });
      child.unref();
      return sendJson(res, 200, {
        ok: true,
        message: 'Installing update in the background. B Square Desktop will relaunch automatically in a few seconds.',
      });
    } catch (err) {
      return sendJson(res, 500, { error: err?.message || 'Failed to start Windows updater.' });
    }
  });
}

function handleUploadUpdateZip(req, res) {
  if (!guardLocalMutation(req, res)) return;
  if (!fs.existsSync(UPDATER_SCRIPT)) {
    return sendJson(res, 404, { error: 'Updater script Update-BSquare-Windows.ps1 was not found.' });
  }
  const MAX_BYTES = 60 * 1024 * 1024; // 60 MB max ZIP upload
  const chunks = [];
  let totalBytes = 0;
  let aborted = false;

  req.on('data', (chunk) => {
    totalBytes += chunk.length;
    if (totalBytes > MAX_BYTES) {
      aborted = true;
      sendJson(res, 413, { error: 'Update ZIP exceeds the 60 MB limit.' });
      req.destroy();
      return;
    }
    chunks.push(chunk);
  });

  req.on('end', () => {
    if (aborted) return;
    try {
      const buf = Buffer.concat(chunks);
      // Verify standard ZIP magic header (PK\x03\x04)
      if (buf.length < 22 || buf[0] !== 0x50 || buf[1] !== 0x4b || buf[2] !== 0x03 || buf[3] !== 0x04) {
        return sendJson(res, 400, { error: 'Please select a valid .zip update package (BSquare-Windows-App.zip).' });
      }
      const tempZip = path.join(os.tmpdir(), `bsquare-upload-${Date.now()}.zip`);
      fs.writeFileSync(tempZip, buf);
      const child = spawn(
        'powershell.exe',
        ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', UPDATER_SCRIPT, '-ZipPath', tempZip, '-Port', String(PORT)],
        { cwd: __dirname, detached: true, stdio: 'ignore' }
      );
      child.unref();
      return sendJson(res, 200, {
        ok: true,
        message: 'Installing update from your ZIP package. B Square Desktop will relaunch automatically in a few seconds.',
      });
    } catch (err) {
      return sendJson(res, 500, { error: err?.message || 'Unable to process update ZIP file.' });
    }
  });
}

function handleGetSmtpStatus(res) {
  return sendJson(res, 200, {
    ok: true,
    smtp: toPublicSmtpConfig(readSmtpConfig()),
    logs: readReminderLog().slice(0, 60),
  });
}

function handleSaveSmtpConfig(req, res) {
  if (!guardLocalMutation(req, res)) return;
  readJsonBody(req, res, 32 * 1024, (body) => {
    try {
      const saved = saveSmtpConfig(body || {});
      return sendJson(res, 200, { ok: true, smtp: toPublicSmtpConfig(saved) });
    } catch (err) {
      return sendJson(res, 400, { ok: false, error: err?.message || 'Could not save SMTP settings.' });
    }
  });
}

function handleTestSmtpEmail(req, res) {
  if (!guardLocalMutation(req, res)) return;
  readJsonBody(req, res, 32 * 1024, async (body) => {
    try {
      const cfg = { ...readSmtpConfig() };
      if (body?.host) cfg.host = String(body.host).trim();
      if (body?.port) cfg.port = Number(body.port) || cfg.port;
      if (body?.secure !== undefined) cfg.secure = Boolean(body.secure);
      if (body?.user) cfg.user = String(body.user).trim();
      if (body?.pass) cfg.pass = String(body.pass).replace(/\s+/g, '');
      if (body?.fromName) cfg.fromName = String(body.fromName).trim();
      const target = String(body?.to || cfg.user || '').trim();
      if (!cfg.user) {
        return sendJson(res, 400, { ok: false, error: 'Enter your Sender Email Address (e.g. bsquareandassociates@gmail.com) first.' });
      }
      if (!target) {
        return sendJson(res, 400, { ok: false, error: 'Enter a valid recipient email address first.' });
      }
      const subject = 'B Square Desktop — Test Payment Reminder Email';
      const text = [
        'Hello,',
        '',
        'This is a test email from your B Square and Associates Windows Connected Billing Console.',
        'Your SMTP configuration is working properly and ready to send automatic client payment reminders!',
        '',
        `Sent At: ${new Date().toLocaleString()}`,
        `SMTP Server: ${cfg.host}:${cfg.port} (${cfg.secure ? 'SSL/TLS' : 'STARTTLS'})`,
      ].join('\n');
      const result = await sendSmtpEmail({ to: target, cc: '', subject, text, config: cfg });
      appendReminderLog({
        channel: 'EMAIL',
        mode: 'TEST',
        invoiceNumber: 'TEST',
        clientName: 'Self Test',
        recipient: target,
        tone: 'AUTO',
        status: 'SENT',
      });
      return sendJson(res, 200, {
        ok: true,
        message: `Test email sent successfully to ${target}!`,
        accepted: result.accepted,
        logs: readReminderLog().slice(0, 60),
      });
    } catch (err) {
      const msg = err?.message || 'Test email failed.';
      appendReminderLog({
        channel: 'EMAIL',
        mode: 'TEST',
        invoiceNumber: 'TEST',
        clientName: 'Self Test',
        recipient: String(body?.to || ''),
        tone: 'AUTO',
        status: 'FAILED',
        error: msg,
      });
      return sendJson(res, 400, { ok: false, error: msg, logs: readReminderLog().slice(0, 60) });
    }
  });
}

function handleSendReminderEmail(req, res) {
  if (!guardLocalMutation(req, res)) return;
  readJsonBody(req, res, 64 * 1024, async (body) => {
    const invoiceNumber = String(body?.invoiceNumber || '').trim().slice(0, 60);
    const clientName = String(body?.clientName || '').trim().slice(0, 150);
    const to = String(body?.to || '').trim();
    const cc = String(body?.cc || '').trim();
    const subject = String(body?.subject || '').trim().slice(0, 220);
    const text = String(body?.text || '').trim().slice(0, 12000);
    const tone = String(body?.tone || 'AUTO').trim().slice(0, 20);
    const mode = body?.isAuto ? 'AUTO' : 'MANUAL';

    if (!to || !subject || !text) {
      return sendJson(res, 400, { ok: false, error: 'Recipient email, subject, and message are required.' });
    }

    try {
      const cfg = readSmtpConfig();
      if (!cfg.enabled || !cfg.user || !cfg.pass) {
        return sendJson(res, 400, { ok: false, error: 'Enable and configure SMTP (Gmail App Password) in the Reminders tab first.' });
      }
      const result = await sendSmtpEmail({ to, cc, subject, text, config: cfg });
      const logs = appendReminderLog({
        channel: 'EMAIL',
        mode,
        invoiceNumber,
        clientName,
        recipient: to,
        tone,
        status: 'SENT',
      });
      if (body?.markAutoRunDate) {
        saveSmtpConfig({ lastAutoRunDate: String(body.markAutoRunDate).slice(0, 10) });
      }
      return sendJson(res, 200, {
        ok: true,
        accepted: result.accepted,
        smtp: toPublicSmtpConfig(readSmtpConfig()),
        logs: logs.slice(0, 60),
      });
    } catch (err) {
      const msg = err?.message || 'Failed to send reminder email.';
      const logs = appendReminderLog({
        channel: 'EMAIL',
        mode,
        invoiceNumber,
        clientName,
        recipient: to,
        tone,
        status: 'FAILED',
        error: msg,
      });
      return sendJson(res, 400, { ok: false, error: msg, logs: logs.slice(0, 60) });
    }
  });
}

function handleLogLocalReminder(req, res) {
  if (!guardLocalMutation(req, res)) return;
  readJsonBody(req, res, 16 * 1024, (body) => {
    const logs = appendReminderLog({
      channel: String(body?.channel || 'WHATSAPP').slice(0, 20),
      mode: String(body?.mode || 'MANUAL').slice(0, 20),
      invoiceNumber: String(body?.invoiceNumber || '').slice(0, 60),
      clientName: String(body?.clientName || '').slice(0, 150),
      recipient: String(body?.recipient || '').slice(0, 150),
      tone: String(body?.tone || 'AUTO').slice(0, 20),
      status: String(body?.status || 'OPENED').slice(0, 20),
      error: String(body?.error || '').slice(0, 200),
    });
    return sendJson(res, 200, { ok: true, logs: logs.slice(0, 60) });
  });
}

function serveStaticFile(reqPath, res) {
  let cleanPath;
  try {
    cleanPath = decodeURIComponent(reqPath.split('?')[0]);
  } catch {
    res.writeHead(400);
    return res.end('Bad Request');
  }

  const relativePath = cleanPath === '/' ? 'index.html' : cleanPath.replace(/^\/+/, '');
  const resolved = path.resolve(PUBLIC_DIR, relativePath);

  // Strict directory confinement check
  if (resolved !== PUBLIC_DIR && !resolved.startsWith(PUBLIC_DIR + path.sep)) {
    res.writeHead(403);
    return res.end('Forbidden');
  }

  let fileToServe = resolved;
  if (!fs.existsSync(fileToServe) || fs.statSync(fileToServe).isDirectory()) {
    // Fallback to SPA entry only for non-file routes
    if (!path.extname(relativePath)) {
      fileToServe = path.resolve(PUBLIC_DIR, 'index.html');
    } else {
      res.writeHead(404);
      return res.end('Not Found');
    }
  }

  const ext = path.extname(fileToServe).toLowerCase();
  const contentType = MIME_TYPES[ext] || 'application/octet-stream';
  setSecurityHeaders(res);
  res.writeHead(200, {
    'Content-Type': contentType,
    'Cache-Control': ext === '.html' ? 'no-cache' : 'public, max-age=300',
  });
  fs.createReadStream(fileToServe).pipe(res);
}

const server = http.createServer((req, res) => {
  const urlPath = (req.url || '/').split('?')[0];

  if (req.method === 'GET' && urlPath === '/api/health') {
    const cfg = loadFirebaseClientConfig();
    const appVersion = readAppVersion();
    return sendJson(res, 200, {
      status: 'ok',
      service: 'B Square Windows Connected Server',
      pid: process.pid,
      versionName: appVersion.versionName,
      versionCode: appVersion.versionCode,
      supportsZipUpload: true,
      supportsAutoEmail: true,
      startedAt: STARTED_AT,
      port: PORT,
      host: HOST,
      lanMode: ALLOW_LAN,
      lanUrls: getLanUrls(),
      firebaseReady: cfg.ready,
      projectId: cfg.firebase.projectId,
      databaseId: cfg.databaseId,
      configSource: cfg.configSource,
    });
  }

  if (req.method === 'GET' && urlPath === '/api/client-config') {
    const cfg = loadFirebaseClientConfig();
    return sendJson(res, 200, {
      ...cfg,
      appVersion: readAppVersion(),
      updateConfig: readUpdateConfig(),
      server: {
        port: PORT,
        lanMode: ALLOW_LAN,
        lanUrls: getLanUrls(),
        startedAt: STARTED_AT,
      },
    });
  }

  if (req.method === 'GET' && urlPath === '/api/updates/status') {
    return sendJson(res, 200, {
      ok: true,
      version: readAppVersion(),
      config: readUpdateConfig(),
    });
  }

  if (req.method === 'POST' && urlPath === '/api/updates/config') {
    return handleSaveUpdateConfig(req, res);
  }

  if (req.method === 'POST' && urlPath === '/api/updates/check') {
    return handleCheckUpdate(req, res);
  }

  if (req.method === 'POST' && urlPath === '/api/updates/apply') {
    return handleApplyUpdate(req, res);
  }

  if (req.method === 'POST' && urlPath === '/api/updates/upload-zip') {
    return handleUploadUpdateZip(req, res);
  }

  if (req.method === 'POST' && urlPath === '/api/export-backup') {
    return handleSaveBackup(req, res);
  }

  if (req.method === 'GET' && urlPath === '/api/reminders/smtp-status') {
    return handleGetSmtpStatus(res);
  }

  if (req.method === 'POST' && urlPath === '/api/reminders/smtp-config') {
    return handleSaveSmtpConfig(req, res);
  }

  if (req.method === 'POST' && urlPath === '/api/reminders/smtp-test') {
    return handleTestSmtpEmail(req, res);
  }

  if (req.method === 'POST' && urlPath === '/api/reminders/send-email') {
    return handleSendReminderEmail(req, res);
  }

  if (req.method === 'POST' && urlPath === '/api/reminders/log') {
    return handleLogLocalReminder(req, res);
  }

  if (req.method === 'GET' || req.method === 'HEAD') {
    return serveStaticFile(req.url || '/', res);
  }

  return sendJson(res, 405, { error: 'Method Not Allowed' });
});

server.listen(PORT, HOST, () => {
  try {
    fs.writeFileSync(path.resolve(__dirname, 'server.pid'), String(process.pid), 'ascii');
  } catch {
    // Ignore optional pid write failure
  }
  const cfg = loadFirebaseClientConfig();
  console.log('');
  console.log('==============================================================');
  console.log('  B SQUARE AND ASSOCIATES — Windows Connected Server Running  ');
  console.log('==============================================================');
  console.log(`  Desktop URL : http://localhost:${PORT}`);
  if (ALLOW_LAN) {
    for (const u of getLanUrls()) {
      console.log(`  Office LAN  : ${u}`);
    }
  }
  console.log(`  Cloud Sync  : ${cfg.ready ? `Connected (${cfg.firebase.projectId})` : 'Pending Firebase config'}`);
  console.log(`  Database ID : ${cfg.databaseId || '(not configured)'}`);
  console.log('  Keep this window open while working in B Square Desktop.');
  console.log('==============================================================');
  console.log('');
});
