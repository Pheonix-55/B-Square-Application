// Zero-dependency RFC 5321/4616 SMTP-over-TLS & STARTTLS email sender for B Square Windows Companion.
// Credentials are stored strictly on this Windows PC (smtp-config.json) and never uploaded to cloud/Firestore.

import fs from 'node:fs';
import net from 'node:net';
import path from 'node:path';
import tls from 'node:tls';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

export const SMTP_CONFIG_FILE = path.resolve(__dirname, 'smtp-config.json');
export const REMINDER_LOG_FILE = path.resolve(__dirname, 'reminder-log.json');
const MAX_LOG_ENTRIES = 150;

export const DEFAULT_SMTP_CONFIG = {
  enabled: false,
  autoSendDaily: false,
  dailyHour: 10,
  host: 'smtp.gmail.com',
  port: 465,
  secure: true,
  user: '',
  pass: '',
  fromName: 'B Square and Associates',
  ccSelf: true,
  lastAutoRunDate: '',
  updatedAt: '',
};

export function readSmtpConfig() {
  if (!fs.existsSync(SMTP_CONFIG_FILE)) return { ...DEFAULT_SMTP_CONFIG };
  try {
    const raw = JSON.parse(fs.readFileSync(SMTP_CONFIG_FILE, 'utf8'));
    const port = Math.min(65535, Math.max(1, Number(raw.port || 465) || 465));
    return {
      enabled: Boolean(raw.enabled),
      autoSendDaily: Boolean(raw.autoSendDaily),
      dailyHour: Math.min(23, Math.max(0, Math.round(Number(raw.dailyHour ?? 10)))),
      host: String(raw.host || 'smtp.gmail.com').trim(),
      port,
      secure: raw.secure !== undefined ? Boolean(raw.secure) : port === 465,
      user: String(raw.user || '').trim(),
      pass: String(raw.pass || ''),
      fromName: String(raw.fromName || 'B Square and Associates').trim(),
      ccSelf: raw.ccSelf !== false,
      lastAutoRunDate: String(raw.lastAutoRunDate || '').trim(),
      updatedAt: String(raw.updatedAt || '').trim(),
    };
  } catch {
    return { ...DEFAULT_SMTP_CONFIG };
  }
}

export function toPublicSmtpConfig(cfg = readSmtpConfig()) {
  const hasPassword = Boolean(cfg.pass && cfg.pass.length > 0);
  return {
    enabled: Boolean(cfg.enabled),
    autoSendDaily: Boolean(cfg.autoSendDaily),
    dailyHour: Number(cfg.dailyHour ?? 10),
    host: cfg.host,
    port: cfg.port,
    secure: Boolean(cfg.secure),
    user: cfg.user,
    fromName: cfg.fromName,
    ccSelf: Boolean(cfg.ccSelf),
    lastAutoRunDate: cfg.lastAutoRunDate || '',
    updatedAt: cfg.updatedAt || '',
    hasPassword,
    configured: Boolean(cfg.enabled && cfg.host && cfg.user && hasPassword),
  };
}

export function saveSmtpConfig(patch = {}) {
  const current = readSmtpConfig();
  const host = String(patch.host ?? current.host).trim().slice(0, 120);
  const port = Math.min(65535, Math.max(1, Number(patch.port ?? current.port) || 465));
  const secure = patch.secure !== undefined ? Boolean(patch.secure) : port === 465;
  const user = String(patch.user ?? current.user).trim().slice(0, 120);
  const fromName = String(patch.fromName ?? current.fromName).trim().slice(0, 120) || 'B Square and Associates';
  const dailyHour = Math.min(23, Math.max(0, Math.round(Number(patch.dailyHour ?? current.dailyHour))));
  const clearPassword = patch.clearPassword === true;
  const incomingPass = typeof patch.pass === 'string' ? patch.pass.replace(/\s+/g, '') : '';
  const pass = clearPassword ? '' : (incomingPass ? incomingPass.slice(0, 200) : current.pass);

  if ((patch.enabled || pass) && (!user || !/^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$/.test(user))) {
    throw new Error('Please enter a valid Sender Email Address (e.g. bsquareandassociates@gmail.com).');
  }
  if (patch.enabled && !host) {
    throw new Error('SMTP host is required.');
  }
  if (patch.enabled && !pass) {
    throw new Error('Please enter your email App Password (16 characters for Gmail).');
  }

  const next = {
    enabled: patch.enabled !== undefined ? Boolean(patch.enabled) : current.enabled,
    autoSendDaily: patch.autoSendDaily !== undefined ? Boolean(patch.autoSendDaily) : current.autoSendDaily,
    dailyHour,
    host,
    port,
    secure,
    user,
    pass,
    fromName,
    ccSelf: patch.ccSelf !== undefined ? Boolean(patch.ccSelf) : current.ccSelf,
    lastAutoRunDate: patch.lastAutoRunDate !== undefined ? String(patch.lastAutoRunDate).slice(0, 10) : current.lastAutoRunDate,
    updatedAt: new Date().toISOString(),
  };

  fs.writeFileSync(SMTP_CONFIG_FILE, JSON.stringify(next, null, 2) + '\n', { encoding: 'utf8', mode: 0o600 });
  return next;
}

export function readReminderLog() {
  if (!fs.existsSync(REMINDER_LOG_FILE)) return [];
  try {
    const parsed = JSON.parse(fs.readFileSync(REMINDER_LOG_FILE, 'utf8'));
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export function appendReminderLog(entry) {
  const existing = readReminderLog();
  const next = [
    {
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      timestamp: new Date().toISOString(),
      channel: String(entry.channel || 'EMAIL'),
      mode: String(entry.mode || 'MANUAL'),
      invoiceNumber: String(entry.invoiceNumber || ''),
      clientName: String(entry.clientName || ''),
      recipient: String(entry.recipient || ''),
      tone: String(entry.tone || 'AUTO'),
      status: String(entry.status || 'SENT'),
      error: String(entry.error || '').slice(0, 300),
    },
    ...existing,
  ].slice(0, MAX_LOG_ENTRIES);
  try {
    fs.writeFileSync(REMINDER_LOG_FILE, JSON.stringify(next, null, 2) + '\n', 'utf8');
  } catch {
    // Non-fatal log persistence failure
  }
  return next;
}

function sanitizeHeaderValue(value) {
  return String(value || '').replace(/[\r\n]+/g, ' ').trim();
}

function encodeMimeWordUtf8(text) {
  const clean = sanitizeHeaderValue(text);
  if (/^[\x20-\x7E]*$/.test(clean)) return clean;
  return `=?UTF-8?B?${Buffer.from(clean, 'utf8').toString('base64')}?=`;
}

function wrapBase64(b64) {
  return b64.replace(/.{1,76}/g, '$&\r\n').replace(/\r\n$/, '');
}

function parseEmailList(raw) {
  return String(raw || '')
    .split(/[,;]+/)
    .map((e) => e.trim())
    .filter((e) => /^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$/.test(e));
}

function buildMimeMessage({ fromName, fromEmail, toList, ccList, subject, text }) {
  const safeFromName = encodeMimeWordUtf8(fromName || 'B Square and Associates');
  const fromHeader = `${safeFromName} <${sanitizeHeaderValue(fromEmail)}>`;
  const headers = [
    `From: ${fromHeader}`,
    `To: ${toList.map(sanitizeHeaderValue).join(', ')}`,
    ...(ccList.length ? [`Cc: ${ccList.map(sanitizeHeaderValue).join(', ')}`] : []),
    `Reply-To: ${sanitizeHeaderValue(fromEmail)}`,
    `Subject: ${encodeMimeWordUtf8(subject)}`,
    `Date: ${new Date().toUTCString()}`,
    `Message-ID: <${Date.now()}.${Math.random().toString(36).slice(2, 10)}@bsquare-desktop>`,
    'MIME-Version: 1.0',
    'Content-Type: text/plain; charset="UTF-8"',
    'Content-Transfer-Encoding: base64',
    'X-Mailer: B Square Desktop Reminder Engine',
  ];
  const bodyB64 = wrapBase64(Buffer.from(String(text || '').replace(/\r?\n/g, '\r\n'), 'utf8').toString('base64'));
  return `${headers.join('\r\n')}\r\n\r\n${bodyB64}\r\n`;
}

function createSmtpReader(socket, timeoutMs = 15000) {
  let buffer = '';
  let closed = false;
  let pending = null;
  let timer = null;

  const clearWait = () => {
    if (timer) {
      clearTimeout(timer);
      timer = null;
    }
    const p = pending;
    pending = null;
    return p;
  };

  const failPending = (err) => {
    const p = clearWait();
    if (p) p.reject(err);
  };

  const tryParse = () => {
    if (!pending) return;
    const lines = buffer.split(/\r?\n/);
    // Keep trailing incomplete fragment
    const completeLines = lines.slice(0, -1);
    const collected = [];
    for (let i = 0; i < completeLines.length; i++) {
      const line = completeLines[i];
      collected.push(line);
      // Final line of SMTP reply has space at index 3 (e.g. "250 OK"), continuation has "-"
      if (/^\d{3} /.test(line) || /^\d{3}$/.test(line)) {
        const code = Number(line.slice(0, 3));
        const consumed = completeLines.slice(0, i + 1).join('\r\n') + '\r\n';
        buffer = buffer.slice(consumed.length);
        const p = clearWait();
        if (p) p.resolve({ code, lines: collected, raw: collected.join('\n') });
        return;
      }
    }
  };

  const onData = (chunk) => {
    buffer += chunk.toString('utf8');
    tryParse();
  };
  const onError = (err) => failPending(err);
  const onClose = () => {
    closed = true;
    failPending(new Error('SMTP connection closed unexpectedly.'));
  };

  socket.on('data', onData);
  socket.on('error', onError);
  socket.on('close', onClose);

  const readReply = () =>
    new Promise((resolve, reject) => {
      if (closed) return reject(new Error('SMTP socket is closed.'));
      pending = { resolve, reject };
      timer = setTimeout(() => {
        failPending(new Error('SMTP server timed out while waiting for a response.'));
      }, timeoutMs);
      tryParse();
    });

  const detach = () => {
    socket.off('data', onData);
    socket.off('error', onError);
    socket.off('close', onClose);
  };

  return { readReply, detach };
}

function writeLine(socket, line) {
  return new Promise((resolve, reject) => {
    socket.write(`${line}\r\n`, 'utf8', (err) => (err ? reject(err) : resolve()));
  });
}

function friendlySmtpError(err, host) {
  const msg = String(err?.message || err || 'SMTP error');
  if (/535|Username and Password not accepted|BadCredentials|Invalid login/i.test(msg)) {
    if (/gmail/i.test(host || '')) {
      return 'Gmail rejected login. Make sure 2-Step Verification is ON and use a 16-character Google App Password (not your regular Gmail password).';
    }
    return `Authentication failed: ${msg}`;
  }
  if (/ENOTFOUND|EAI_AGAIN/i.test(msg)) return `Could not reach SMTP host "${host}". Check your internet connection or host name.`;
  if (/ECONNREFUSED|ETIMEDOUT/i.test(msg)) return `Connection to ${host} was refused or timed out. Verify port (465 SSL or 587 STARTTLS).`;
  return msg;
}

export async function sendSmtpEmail({ to, cc = '', subject, text, config = null }) {
  const cfg = config || readSmtpConfig();
  if (!cfg.host || !cfg.user || !cfg.pass) {
    throw new Error('SMTP is not configured yet. Enter your Gmail address and App Password first.');
  }
  const toList = parseEmailList(to);
  if (!toList.length) {
    throw new Error('Client does not have a valid email address.');
  }
  const ccSet = new Set(parseEmailList(cc));
  if (cfg.ccSelf && /^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$/.test(cfg.user)) {
    ccSet.add(cfg.user);
  }
  toList.forEach((addr) => ccSet.delete(addr));
  const ccList = [...ccSet];
  const allRecipients = [...toList, ...ccList];

  let socket = null;
  let reader = null;

  try {
    socket = await new Promise((resolve, reject) => {
      const s = cfg.secure
        ? tls.connect({ host: cfg.host, port: cfg.port, servername: cfg.host, timeout: 15000 })
        : net.connect({ host: cfg.host, port: cfg.port, timeout: 15000 });
      const onErr = (err) => reject(err);
      const onTimeout = () => {
        s.destroy();
        reject(new Error('SMTP connection timed out.'));
      };
      s.once('error', onErr);
      s.once('timeout', onTimeout);
      s.once(cfg.secure ? 'secureConnect' : 'connect', () => {
        s.off('error', onErr);
        s.off('timeout', onTimeout);
        resolve(s);
      });
    });

    reader = createSmtpReader(socket);
    const greet = await reader.readReply();
    if (greet.code !== 220) throw new Error(`SMTP greeting failed (${greet.code}): ${greet.raw}`);

    const cmd = async (line, expectedCodes) => {
      await writeLine(socket, line);
      const reply = await reader.readReply();
      if (!expectedCodes.includes(reply.code)) {
        throw new Error(`SMTP error (${reply.code}): ${reply.raw}`);
      }
      return reply;
    };

    await cmd('EHLO bsquare.local', [250]);

    if (!cfg.secure) {
      await cmd('STARTTLS', [220]);
      reader.detach();
      socket = await new Promise((resolve, reject) => {
        const tlsSock = tls.connect({ socket, servername: cfg.host, timeout: 15000 });
        tlsSock.once('error', reject);
        tlsSock.once('secureConnect', () => resolve(tlsSock));
      });
      reader = createSmtpReader(socket);
      await cmd('EHLO bsquare.local', [250]);
    }

    await cmd('AUTH LOGIN', [334]);
    await cmd(Buffer.from(cfg.user, 'utf8').toString('base64'), [334]);
    await cmd(Buffer.from(cfg.pass, 'utf8').toString('base64'), [235]);

    await cmd(`MAIL FROM:<${sanitizeHeaderValue(cfg.user)}>`, [250]);
    for (const rcpt of allRecipients) {
      await cmd(`RCPT TO:<${sanitizeHeaderValue(rcpt)}>`, [250, 251]);
    }
    await cmd('DATA', [354]);

    const mime = buildMimeMessage({
      fromName: cfg.fromName,
      fromEmail: cfg.user,
      toList,
      ccList,
      subject,
      text,
    });
    // Dot-stuffing per RFC 5321 Section 4.5.2
    const stuffed = mime.replace(/(^|\r\n)\./g, '$1..');
    await writeLine(socket, `${stuffed}\r\n.`);
    const dataReply = await reader.readReply();
    if (dataReply.code !== 250) {
      throw new Error(`Message rejected (${dataReply.code}): ${dataReply.raw}`);
    }

    try {
      await cmd('QUIT', [221, 250]);
    } catch {
      // Ignore clean-close quirks after message accepted
    }
    return { ok: true, accepted: allRecipients, response: dataReply.raw };
  } catch (err) {
    throw new Error(friendlySmtpError(err, cfg.host));
  } finally {
    try { reader?.detach(); } catch { /* noop */ }
    try { socket?.end(); socket?.destroy(); } catch { /* noop */ }
  }
}
