#!/usr/bin/env node
/**
 * Builds the unified Windows release bundle (windows-app/BSquare-Windows-App.zip)
 * and SHA-256 verified update manifest (windows-app/release-manifest.json)
 * synchronized with /app-release.json (the same version used by app/build.gradle.kts).
 */

import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT = path.resolve(__dirname, '..');
const RELEASE_META_PATH = path.join(ROOT, 'app-release.json');
const COMPANION_DIR = path.join(ROOT, 'windows-companion');
const OUT_DIR = path.join(ROOT, 'windows-app');
const ZIP_NAME = 'BSquare-Windows-App.zip';
const ZIP_PATH = path.join(OUT_DIR, ZIP_NAME);
const MANIFEST_PATH = path.join(OUT_DIR, 'release-manifest.json');
const VERSION_PATH = path.join(COMPANION_DIR, 'version.json');

const releaseMeta = JSON.parse(fs.readFileSync(RELEASE_META_PATH, 'utf8'));
const versionInfo = {
  versionName: String(releaseMeta.versionName || '1.0.0'),
  versionCode: Number(releaseMeta.versionCode || 1),
  releasedAt: String(releaseMeta.releasedAt || new Date().toISOString()),
  releaseNotes: String(releaseMeta.releaseNotes || ''),
};

// Keep windows-companion/version.json strictly synchronized with app-release.json
fs.writeFileSync(VERSION_PATH, JSON.stringify(versionInfo, null, 2) + '\n', 'utf8');
fs.mkdirSync(OUT_DIR, { recursive: true });

// Package BSquare-Windows-App.zip cleanly using Python zipfile (cross-platform, zero npm deps)
const pyScript = `
import os, sys, zipfile
root = sys.argv[1]
comp = sys.argv[2]
out_zip = sys.argv[3]
gs_path = os.path.join(root, 'app', 'google-services.json')
xml_path = os.path.join(root, 'app', 'src', 'main', 'res', 'values', 'firebase_applet_config.xml')
with zipfile.ZipFile(out_zip, 'w', zipfile.ZIP_DEFLATED) as zf:
    for cur, dirs, files in os.walk(comp):
        dirs[:] = sorted(d for d in dirs if d not in ('backups', 'node_modules', '.git', 'updates-staging'))
        for fn in sorted(files):
            if fn in ('.env', 'update-config.json', 'smtp-config.json', 'reminder-log.json'):
                continue
            full = os.path.join(cur, fn)
            rel = os.path.relpath(full, comp)
            zf.write(full, os.path.join('BSquare-Windows-App', rel))
    if os.path.exists(gs_path):
        zf.write(gs_path, 'BSquare-Windows-App/config/google-services.json')
    if os.path.exists(xml_path):
        zf.write(xml_path, 'BSquare-Windows-App/config/firebase_applet_config.xml')
`;

execFileSync('python3', ['-c', pyScript, ROOT, COMPANION_DIR, ZIP_PATH], { stdio: 'inherit' });

const zipBuf = fs.readFileSync(ZIP_PATH);
const sha256 = crypto.createHash('sha256').update(zipBuf).digest('hex');

const manifest = {
  app: 'B Square and Associates',
  channel: 'stable',
  versionName: versionInfo.versionName,
  versionCode: versionInfo.versionCode,
  releasedAt: versionInfo.releasedAt,
  releaseNotes: versionInfo.releaseNotes,
  packageFile: ZIP_NAME,
  downloadUrl: ZIP_NAME,
  sizeBytes: zipBuf.length,
  sha256,
};

fs.writeFileSync(MANIFEST_PATH, JSON.stringify(manifest, null, 2) + '\n', 'utf8');
console.log(`Synchronized Windows release v${versionInfo.versionName} (build ${versionInfo.versionCode}) -> ${ZIP_NAME} (${zipBuf.length} bytes, sha256=${sha256.slice(0, 12)}...)`);
