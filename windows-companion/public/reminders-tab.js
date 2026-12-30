// Payment Reminders & Auto-Email Center UI for B Square Windows Companion (Zero innerHTML)

import {
  buildInvoiceMessage,
  buildReminderEmailPayload,
  daysPastDueInvoice,
  el,
  formatDisplayDate,
  formatInr,
  getInvoiceReminderBucket,
  invoiceBalancePaise,
  invoiceReimbursementPaise,
  isInvoiceReminderDueToday,
  openWhatsAppWeb,
  REMINDER_TONES,
  SMTP_PRESETS,
  todayIso,
} from './utils.js';
import {
  logReminderSent,
  setInvoiceReminderConfig,
} from './firebase-sync.js';

export async function fetchSmtpStatus() {
  const res = await fetch('/api/reminders/smtp-status', { cache: 'no-store' });
  if (!res.ok) return null;
  const data = await res.json().catch(() => null);
  return data?.ok ? data : null;
}

export async function sendReminderViaLocalSmtp(payload) {
  const res = await fetch('/api/reminders/send-email', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Requested-With': 'BSquareDesktop',
    },
    body: JSON.stringify(payload),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(data.error || 'Could not send email via local SMTP.');
  }
  return data;
}

export async function logLocalReminderEvent(payload) {
  try {
    const res = await fetch('/api/reminders/log', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Requested-With': 'BSquareDesktop',
      },
      body: JSON.stringify(payload),
    });
    const data = await res.json().catch(() => null);
    return data?.logs || null;
  } catch {
    return null;
  }
}

export async function dispatchSingleInvoiceEmail(ctx, invoice, client, tone = 'AUTO', { isAuto = false, markAutoRunDate = '' } = {}) {
  const emailPayload = buildReminderEmailPayload(ctx.state.firmProfile, invoice, client, tone);
  if (!emailPayload.to) {
    throw new Error(`No email address saved for ${invoice.clientName}.`);
  }

  if (ctx.state.smtpConfig?.configured) {
    const data = await sendReminderViaLocalSmtp({
      invoiceNumber: invoice.invoiceNumber,
      clientName: invoice.clientName,
      to: emailPayload.to,
      cc: emailPayload.cc,
      subject: emailPayload.subject,
      text: emailPayload.body,
      tone: emailPayload.toneUsed,
      isAuto,
      markAutoRunDate,
    });
    if (data.smtp) ctx.state.smtpConfig = data.smtp;
    if (data.logs) ctx.state.reminderLogs = data.logs;
    if (ctx.perms.canManageBilling) {
      try {
        await logReminderSent(ctx.ownerUid, invoice, emailPayload.to);
      } catch {
        // Non-fatal Firestore sync notice
      }
    }
    return { method: 'SMTP', to: emailPayload.to };
  }

  if (isAuto) {
    throw new Error('Auto-Email SMTP is not configured.');
  }

  const subj = encodeURIComponent(emailPayload.subject);
  const bodyTxt = encodeURIComponent(emailPayload.body);
  window.open(`mailto:${encodeURIComponent(emailPayload.to)}?subject=${subj}&body=${bodyTxt}`, '_self');
  if (ctx.perms.canManageBilling) {
    try { await logReminderSent(ctx.ownerUid, invoice, emailPayload.to); } catch { /* noop */ }
  }
  const nextLogs = await logLocalReminderEvent({
    channel: 'EMAIL',
    mode: 'MAILTO',
    invoiceNumber: invoice.invoiceNumber,
    clientName: invoice.clientName,
    recipient: emailPayload.to,
    tone: emailPayload.toneUsed,
    status: 'OPENED',
  });
  if (nextLogs) ctx.state.reminderLogs = nextLogs;
  return { method: 'MAILTO', to: emailPayload.to };
}

export async function runAutoDailyEmailCheck(ctx, renderApp) {
  const smtp = ctx.state.smtpConfig;
  if (!smtp?.configured || !smtp.autoSendDaily || !ctx.perms.canManageBilling) return;
  if (ctx.state.autoEmailCheckedSession) return;
  const today = todayIso();
  const nowHour = new Date().getHours();
  if (smtp.lastAutoRunDate === today || nowHour < Number(smtp.dailyHour ?? 10)) return;

  const due = ctx.state.invoices.filter((inv) => {
    if (!isInvoiceReminderDueToday(inv, today)) return false;
    const client = ctx.state.clients.find((c) => c.id === inv.clientId);
    const to = String(client?.email || inv.clientEmail || '').trim();
    return Boolean(to);
  });

  if (!due.length) return;
  ctx.state.autoEmailCheckedSession = true;

  let sentCount = 0;
  let failedCount = 0;
  for (let i = 0; i < due.length; i++) {
    const inv = due[i];
    const client = ctx.state.clients.find((c) => c.id === inv.clientId);
    try {
      await dispatchSingleInvoiceEmail(ctx, inv, client, 'AUTO', {
        isAuto: true,
        markAutoRunDate: i === due.length - 1 ? today : '',
      });
      sentCount++;
    } catch {
      failedCount++;
    }
  }
  if (sentCount > 0 || failedCount > 0) {
    ctx.toast(`Auto-Email Scheduler: ${sentCount} reminder(s) sent${failedCount ? `, ${failedCount} failed` : ''}.`);
    renderApp();
  }
}

export function renderRemindersTab(ctx, { renderApp, openInvoiceDetailModal }) {
  const st = ctx.state;
  const today = todayIso();
  const smtp = st.smtpConfig || {
    enabled: false,
    autoSendDaily: false,
    dailyHour: 10,
    host: 'smtp.gmail.com',
    port: 465,
    secure: true,
    user: '',
    fromName: st.firmProfile?.firmName || 'B Square and Associates',
    ccSelf: true,
    hasPassword: false,
    configured: false,
  };

  const openUnpaid = st.invoices.filter(
    (inv) => (inv.status === 'ISSUED' || inv.status === 'PARTIALLY_PAID') && invoiceBalancePaise(inv) > 0
  );

  const overdueList = openUnpaid.filter((i) => getInvoiceReminderBucket(i, today) === 'OVERDUE');
  const dueTodayList = openUnpaid.filter((i) => getInvoiceReminderBucket(i, today) === 'DUE_TODAY');
  const upcomingList = openUnpaid.filter((i) => getInvoiceReminderBucket(i, today) === 'UPCOMING');
  const pausedList = openUnpaid.filter((i) => getInvoiceReminderBucket(i, today) === 'PAUSED');
  const allDueList = [...overdueList, ...dueTodayList].sort((a, b) => (a.dueDate || '').localeCompare(b.dueDate || ''));

  const filter = st.remFilter || 'ALL_DUE';
  const tone = st.remTone || 'AUTO';
  let displayList = allDueList;
  if (filter === 'OVERDUE') displayList = overdueList;
  else if (filter === 'DUE_TODAY') displayList = dueTodayList;
  else if (filter === 'UPCOMING') displayList = upcomingList;
  else if (filter === 'PAUSED') displayList = pausedList;
  displayList = [...displayList].sort((a, b) => (a.dueDate || '').localeCompare(b.dueDate || ''));

  const overdueTotalPaise = overdueList.reduce((s, i) => s + invoiceBalancePaise(i), 0);
  const dueTodayTotalPaise = dueTodayList.reduce((s, i) => s + invoiceBalancePaise(i), 0);
  const dueEmailable = allDueList.filter((inv) => {
    const c = st.clients.find((x) => x.id === inv.clientId);
    return Boolean(String(c?.email || inv.clientEmail || '').trim()) && inv.lastReminderSentDate !== today;
  });

  // Draft form state for SMTP card
  if (!st.smtpDraft) {
    st.smtpDraft = {
      preset: smtp.host === 'smtp.zoho.in' ? 'zoho' : (smtp.host === 'smtp.office365.com' ? 'outlook' : (smtp.host === 'smtp.gmail.com' ? 'gmail' : 'custom')),
      host: smtp.host || 'smtp.gmail.com',
      port: String(smtp.port || 465),
      secure: smtp.secure !== false,
      user: smtp.user || st.firmProfile?.email || '',
      pass: '',
      fromName: smtp.fromName || st.firmProfile?.firmName || 'B Square and Associates',
      ccSelf: smtp.ccSelf !== false,
      enabled: Boolean(smtp.enabled),
      autoSendDaily: Boolean(smtp.autoSendDaily),
      dailyHour: String(smtp.dailyHour ?? 10),
    };
  }
  const d = st.smtpDraft;

  const isValidEmail = (val) => /^[^\s@<>]+@[^\s@<>]+\.[^\s@<>]+$/.test(String(val || '').trim());

  const saveSmtpSettings = async (ev) => {
    const btn = ev.currentTarget;
    const cleanUser = d.user.trim();
    if (!isValidEmail(cleanUser)) {
      ctx.toast('Please enter a valid Sender Email Address (e.g. bsquareandassociates@gmail.com).');
      return;
    }
    try {
      btn.disabled = true;
      const shouldEnable = Boolean(d.enabled || (!smtp.hasPassword && d.pass.trim()));
      const res = await fetch('/api/reminders/smtp-config', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'BSquareDesktop' },
        body: JSON.stringify({
          host: d.host.trim(),
          port: Number(d.port) || 465,
          secure: Boolean(d.secure),
          user: cleanUser,
          pass: d.pass,
          fromName: d.fromName.trim(),
          ccSelf: Boolean(d.ccSelf),
          enabled: shouldEnable,
          autoSendDaily: Boolean(d.autoSendDaily),
          dailyHour: Number(d.dailyHour) || 10,
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Could not save SMTP settings.');
      st.smtpConfig = data.smtp;
      d.user = data.smtp.user || cleanUser;
      d.enabled = Boolean(data.smtp.enabled);
      d.pass = '';
      ctx.toast(data.smtp.configured ? 'Auto-Email SMTP saved and active!' : 'SMTP settings saved locally on this PC.');
      renderApp();
    } catch (err) {
      btn.disabled = false;
      ctx.toast(err.message || 'Could not save SMTP settings.');
    }
  };

  const sendTestEmail = async (ev) => {
    const btn = ev.currentTarget;
    const cleanUser = d.user.trim() || smtp.user || '';
    if (!isValidEmail(cleanUser)) {
      ctx.toast('Please enter your Sender Email Address (e.g. bsquareandassociates@gmail.com) first.');
      return;
    }
    try {
      btn.disabled = true;
      btn.textContent = 'Sending...';
      const res = await fetch('/api/reminders/smtp-test', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Requested-With': 'BSquareDesktop' },
        body: JSON.stringify({
          to: cleanUser,
          host: d.host.trim(),
          port: Number(d.port) || 465,
          secure: Boolean(d.secure),
          user: cleanUser,
          pass: d.pass,
          fromName: d.fromName.trim(),
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (data.logs) st.reminderLogs = data.logs;
      if (!res.ok) throw new Error(data.error || 'Test email failed.');
      ctx.toast(data.message || 'Test email sent!');
      renderApp();
    } catch (err) {
      ctx.toast(err.message || 'Test email failed.');
      renderApp();
    }
  };

  const sendAllDueEmails = async () => {
    if (!smtp.configured) {
      st.showSmtpSetup = true;
      renderApp();
      ctx.toast('Set up your Gmail App Password first to send automatic emails in one click.');
      return;
    }
    if (!dueEmailable.length) {
      ctx.toast('All due clients with email addresses have already been reminded today.');
      return;
    }
    st.sendingBulkReminders = true;
    renderApp();
    let ok = 0;
    let fail = 0;
    for (const inv of dueEmailable) {
      const client = st.clients.find((c) => c.id === inv.clientId);
      try {
        await dispatchSingleInvoiceEmail(ctx, inv, client, tone, { isAuto: false });
        ok++;
      } catch {
        fail++;
      }
    }
    st.sendingBulkReminders = false;
    ctx.toast(`Bulk Email complete: ${ok} sent${fail ? `, ${fail} failed (check log below)` : ''}.`);
    renderApp();
  };

  const kpiStrip = el('div', { className: 'kpi-grid', style: { marginBottom: '16px' } },
    el('div', { className: 'kpi-card', style: { borderTopColor: '#b91c1c' } },
      el('div', { className: 'kpi-label' }, 'OVERDUE INVOICES'),
      el('div', { className: 'kpi-value mono', style: { color: '#b91c1c' } }, String(overdueList.length)),
      el('div', { className: 'kpi-sub' }, `${formatInr(overdueTotalPaise)} pending`)
    ),
    el('div', { className: 'kpi-card', style: { borderTopColor: '#b8892e' } },
      el('div', { className: 'kpi-label' }, 'DUE TODAY'),
      el('div', { className: 'kpi-value mono' }, String(dueTodayList.length)),
      el('div', { className: 'kpi-sub' }, `${formatInr(dueTodayTotalPaise)} pending`)
    ),
    el('div', { className: 'kpi-card', style: { borderTopColor: '#2563eb' } },
      el('div', { className: 'kpi-label' }, 'UPCOMING (7 DAYS)'),
      el('div', { className: 'kpi-value mono' }, String(upcomingList.length)),
      el('div', { className: 'kpi-sub' }, `${pausedList.length} paused`)
    ),
    el('div', { className: 'kpi-card', style: { borderTopColor: smtp.configured ? '#15803d' : '#64748b' } },
      el('div', { className: 'kpi-label' }, 'AUTO-EMAIL (SMTP)'),
      el('div', { className: 'kpi-value', style: { fontSize: '18px', color: smtp.configured ? '#15803d' : '#475569' } },
        smtp.configured ? (smtp.autoSendDaily ? 'Auto Daily ON' : 'Ready (Manual)') : 'Not Set Up'
      ),
      el('div', { className: 'kpi-sub' }, smtp.configured ? (smtp.user || 'Local PC SMTP') : 'Add Gmail App Password')
    )
  );

  const infoBanner = el('div', {
    className: 'card',
    style: {
      padding: '12px 16px',
      marginBottom: '16px',
      background: '#fcfaf5',
      borderLeft: '4px solid var(--gold)',
      display: 'flex',
      justifyContent: 'space-between',
      alignItems: 'center',
      flexWrap: 'wrap',
      gap: '10px',
    },
  },
    el('div', { style: { fontSize: '12.5px', lineHeight: '1.45', maxWidth: '720px' } },
      el('strong', { style: { color: '#0e2439' } }, 'No Meta WhatsApp Business API required: '),
      'WhatsApp reminders open pre-filled in WhatsApp Web for safe one-click sending from your own number (with UPI & bank details). ',
      'Email reminders can be sent ',
      el('strong', {}, 'automatically directly from this PC'),
      ' using your free Gmail App Password.'
    ),
    el('button', {
      className: st.showSmtpSetup ? 'btn btn-sm' : 'btn btn-gold btn-sm',
      onClick: () => { st.showSmtpSetup = !st.showSmtpSetup; renderApp(); },
    }, st.showSmtpSetup ? 'Hide Email Setup' : (smtp.configured ? 'Configure Auto-Email' : 'Set Up Auto-Email (Free)'))
  );

  const smtpCard = st.showSmtpSetup
    ? el('div', { className: 'card', style: { marginBottom: '16px' } },
        el('div', { className: 'card-header' },
          el('h3', { className: 'card-title' }, 'LOCAL AUTO-EMAIL SETUP (GMAIL APP PASSWORD / SMTP)'),
          el('span', { className: 'muted', style: { fontSize: '11.5px' } }, 'Saved only on this Windows PC — never uploaded to the cloud')
        ),
        el('div', { className: 'card-body' },
          el('div', { style: { fontSize: '12px', color: '#475569', background: '#f8fafc', border: '1px solid #e2e8f0', borderRadius: '8px', padding: '10px 12px', marginBottom: '14px', lineHeight: '1.5' } },
            el('strong', {}, 'Quick Gmail Setup (2 minutes, Free): '),
            '1) Turn on 2-Step Verification in your Google Account → ',
            '2) Go to Security → App passwords → create one named "B Square Billing" → ',
            '3) Paste the 16-character password below and click Save + Send Test Email.'
          ),
          el('div', { className: 'form-grid-3' },
            el('div', { className: 'field' },
              el('label', {}, 'Email Provider Preset'),
              el('select', {
                className: 'select-input',
                value: d.preset,
                onChange: (ev) => {
                  d.preset = ev.target.value;
                  const p = SMTP_PRESETS.find((x) => x.value === d.preset);
                  if (p && p.host) {
                    d.host = p.host;
                    d.port = String(p.port);
                    d.secure = p.secure;
                  }
                  renderApp();
                },
              }, ...SMTP_PRESETS.map((p) => el('option', { value: p.value, selected: p.value === d.preset }, p.label)))
            ),
            el('div', { className: 'field' },
              el('label', {}, 'SMTP Host'),
              el('input', { className: 'text-input', value: d.host, placeholder: 'smtp.gmail.com', onInput: (ev) => { d.host = ev.target.value; } })
            ),
            el('div', { className: 'field' },
              el('label', {}, 'Port & Security'),
              el('div', { style: { display: 'flex', gap: '8px', alignItems: 'center' } },
                el('input', { className: 'text-input mono', style: { width: '90px' }, value: d.port, onInput: (ev) => { d.port = ev.target.value; } }),
                el('label', { style: { display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12px', cursor: 'pointer', margin: '0' } },
                  el('input', { type: 'checkbox', checked: d.secure, onChange: (ev) => { d.secure = ev.target.checked; } }),
                  'SSL/TLS (465)'
                )
              )
            ),
            el('div', { className: 'field' },
              el('label', {}, 'Sender Email Address'),
              el('input', { className: 'text-input', type: 'email', value: d.user, placeholder: 'your-email@gmail.com', onInput: (ev) => { d.user = ev.target.value; } })
            ),
            el('div', { className: 'field' },
              el('label', {}, smtp.hasPassword ? 'App Password (leave blank to keep saved)' : '16-Char App Password'),
              el('input', { className: 'text-input mono', type: 'password', value: d.pass, placeholder: smtp.hasPassword ? '••••••••••••••••' : 'xxxx xxxx xxxx xxxx', onInput: (ev) => { d.pass = ev.target.value; } })
            ),
            el('div', { className: 'field' },
              el('label', {}, 'Sender Display Name'),
              el('input', { className: 'text-input', value: d.fromName, placeholder: 'B Square and Associates', onInput: (ev) => { d.fromName = ev.target.value; } })
            )
          ),
          el('div', { style: { display: 'flex', flexWrap: 'wrap', gap: '18px', alignItems: 'center', marginTop: '12px' } },
            el('label', { style: { display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12.5px', cursor: 'pointer' } },
              el('input', { type: 'checkbox', checked: d.enabled, onChange: (ev) => { d.enabled = ev.target.checked; } }),
              'Enable Direct SMTP Sending'
            ),
            el('label', { style: { display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12.5px', cursor: 'pointer' } },
              el('input', { type: 'checkbox', checked: d.autoSendDaily, onChange: (ev) => { d.autoSendDaily = ev.target.checked; } }),
              'Auto-send due reminders daily while PC is open'
            ),
            el('div', { style: { display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12.5px' } },
              el('span', {}, 'After hour:'),
              el('select', { className: 'select-input', style: { width: '96px', height: '32px' }, onChange: (ev) => { d.dailyHour = ev.target.value; } },
                ...[8, 9, 10, 11, 12, 14, 16, 18].map((h) =>
                  el('option', { value: String(h), selected: Number(d.dailyHour) === h }, `${String(h).padStart(2, '0')}:00`)
                )
              )
            ),
            el('label', { style: { display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12.5px', cursor: 'pointer' } },
              el('input', { type: 'checkbox', checked: d.ccSelf, onChange: (ev) => { d.ccSelf = ev.target.checked; } }),
              'CC my email on sent reminders'
            )
          ),
          el('div', { style: { display: 'flex', gap: '8px', flexWrap: 'wrap', marginTop: '14px' } },
            el('button', { className: 'btn btn-primary btn-sm', onClick: saveSmtpSettings }, 'Save SMTP Settings'),
            el('button', { className: 'btn btn-sm', disabled: !smtp.hasPassword && !d.pass, onClick: sendTestEmail }, 'Send Test Email'),
            smtp.lastAutoRunDate
              ? el('span', { className: 'muted', style: { fontSize: '11.5px', alignSelf: 'center', marginLeft: '6px' } }, `Last auto-run: ${formatDisplayDate(smtp.lastAutoRunDate)}`)
              : null
          )
        )
      )
    : null;

  const filterChips = [
    ['ALL_DUE', `All Due (${allDueList.length})`],
    ['OVERDUE', `Overdue (${overdueList.length})`],
    ['DUE_TODAY', `Due Today (${dueTodayList.length})`],
    ['UPCOMING', `Upcoming 7d (${upcomingList.length})`],
    ['PAUSED', `Paused (${pausedList.length})`],
  ];

  const queueToolbar = el('div', { className: 'toolbar', style: { flexWrap: 'wrap', gap: '8px' } },
    el('div', { style: { display: 'flex', gap: '6px', flexWrap: 'wrap', alignItems: 'center' } },
      ...filterChips.map(([id, label]) =>
        el('button', {
          className: `chip${filter === id ? ' active' : ''}`,
          onClick: () => { st.remFilter = id; renderApp(); },
        }, label)
      )
    ),
    el('div', { style: { display: 'flex', gap: '8px', alignItems: 'center', marginLeft: 'auto', flexWrap: 'wrap' } },
      el('select', {
        className: 'select-input',
        style: { height: '34px', fontSize: '12px', width: '150px' },
        onChange: (ev) => { st.remTone = ev.target.value; renderApp(); },
      }, ...REMINDER_TONES.map((t) => el('option', { value: t.value, selected: t.value === tone }, `Tone: ${t.label}`))),
      ctx.perms.canManageBilling
        ? el('button', {
            className: 'btn btn-gold btn-sm',
            disabled: Boolean(st.sendingBulkReminders),
            onClick: sendAllDueEmails,
          }, st.sendingBulkReminders
            ? 'Sending Emails...'
            : smtp.configured
              ? `Send All Due Emails (${dueEmailable.length})`
              : 'Send All Due Emails')
        : null
    )
  );

  const queueTable = el('div', { className: 'card' },
    el('div', { className: 'table-wrap' },
      el('table', {},
        el('thead', {},
          el('tr', {},
            el('th', {}, 'Invoice'),
            el('th', {}, 'Client & Contact'),
            el('th', {}, 'Due / Status'),
            el('th', { className: 'num-col' }, 'Balance'),
            el('th', {}, 'History'),
            el('th', {}, 'Send Reminder')
          )
        ),
        el('tbody', {},
          ...(displayList.length
            ? displayList.map((inv) => {
                const client = st.clients.find((c) => c.id === inv.clientId);
                const email = String(client?.email || inv.clientEmail || '').trim();
                const phone = String(client?.phone || '').trim();
                const daysPast = daysPastDueInvoice(inv, today);
                const bal = invoiceBalancePaise(inv);
                const reimb = invoiceReimbursementPaise(inv);
                const paused = inv.reminderEnabled === false;
                const dueLabel = daysPast > 0
                  ? `${daysPast}d overdue`
                  : (daysPast === 0 ? 'Due today' : `In ${Math.abs(daysPast)}d`);
                const dueColor = paused ? '#64748b' : (daysPast > 0 ? '#b91c1c' : (daysPast === 0 ? '#b8892e' : '#1d4ed8'));

                return el('tr', {},
                  el('td', { className: 'mono', style: { fontWeight: '600', cursor: 'pointer' }, onClick: () => openInvoiceDetailModal(ctx, inv) }, inv.invoiceNumber),
                  el('td', {},
                    el('div', { style: { fontWeight: '600' } }, inv.clientName),
                    el('div', { className: 'muted', style: { fontSize: '11px' } },
                      [phone || 'No phone', email || 'No email'].join(' • ')
                    )
                  ),
                  el('td', {},
                    el('div', { style: { fontWeight: '600', color: dueColor, fontSize: '12px' } }, paused ? 'PAUSED' : dueLabel),
                    el('div', { className: 'muted', style: { fontSize: '11px' } }, formatDisplayDate(inv.dueDate))
                  ),
                  el('td', { className: 'num-col mono' },
                    el('div', { style: { fontWeight: '700' } }, formatInr(bal)),
                    reimb > 0 ? el('div', { className: 'muted', style: { fontSize: '10px' } }, `incl. Reimb ${formatInr(reimb)}`) : null
                  ),
                  el('td', { style: { fontSize: '11.5px' } },
                    el('div', {}, `${Number(inv.reminderCount || 0)} sent`),
                    el('div', { className: 'muted' }, inv.lastReminderSentDate ? formatDisplayDate(inv.lastReminderSentDate) : 'Not sent yet')
                  ),
                  el('td', {},
                    el('div', { style: { display: 'flex', gap: '5px', flexWrap: 'wrap' } },
                      el('button', {
                        className: 'btn btn-green btn-sm',
                        onClick: async () => {
                          const msg = buildInvoiceMessage(st.firmProfile, inv, client, true, tone);
                          openWhatsAppWeb(phone, msg);
                          if (ctx.perms.canManageBilling) {
                            try { await logReminderSent(ctx.ownerUid, inv, email); } catch { /* noop */ }
                          }
                          const logs = await logLocalReminderEvent({
                            channel: 'WHATSAPP',
                            mode: 'MANUAL',
                            invoiceNumber: inv.invoiceNumber,
                            clientName: inv.clientName,
                            recipient: phone || 'WhatsApp Picker',
                            tone,
                            status: 'OPENED',
                          });
                          if (logs) st.reminderLogs = logs;
                          renderApp();
                        },
                      }, 'WhatsApp'),
                      el('button', {
                        className: 'btn btn-primary btn-sm',
                        disabled: !email,
                        title: email ? (smtp.configured ? 'Send directly via SMTP' : 'Open in your Email app') : 'Add client email first',
                        onClick: async (ev) => {
                          const btn = ev.currentTarget;
                          try {
                            btn.disabled = true;
                            const res = await dispatchSingleInvoiceEmail(ctx, inv, client, tone);
                            ctx.toast(res.method === 'SMTP' ? `Reminder emailed to ${res.to}!` : `Opened email draft for ${res.to}.`);
                          } catch (err) {
                            ctx.toast(err.message || 'Email failed.');
                          } finally {
                            btn.disabled = false;
                            renderApp();
                          }
                        },
                      }, smtp.configured ? 'Email Now' : 'Email App'),
                      el('button', {
                        className: 'btn btn-sm',
                        onClick: async () => {
                          const msg = buildInvoiceMessage(st.firmProfile, inv, client, true, tone);
                          try {
                            await navigator.clipboard.writeText(msg);
                            ctx.toast(`Copied reminder for ${inv.invoiceNumber}.`);
                          } catch {
                            ctx.toast('Could not access clipboard.');
                          }
                        },
                      }, 'Copy'),
                      ctx.perms.canManageBilling
                        ? el('button', {
                            className: 'btn btn-sm',
                            onClick: async () => {
                              try {
                                await setInvoiceReminderConfig(ctx.ownerUid, inv, { reminderEnabled: paused });
                                ctx.toast(paused ? `Resumed reminders for ${inv.invoiceNumber}.` : `Paused reminders for ${inv.invoiceNumber}.`);
                              } catch (err) {
                                ctx.toast(err.message || 'Could not update reminder.');
                              }
                            },
                          }, paused ? 'Resume' : 'Pause')
                        : null
                    )
                  )
                );
              })
            : [el('tr', {}, el('td', { colspan: '6', className: 'empty-state' }, 'No invoices in this reminder queue right now. Great job staying on top of collections!'))])
        )
      )
    )
  );

  const logs = Array.isArray(st.reminderLogs) ? st.reminderLogs : [];
  const logCard = el('div', { className: 'card', style: { marginTop: '16px' } },
    el('div', { className: 'card-header' },
      el('h3', { className: 'card-title' }, `RECENT REMINDER DISPATCH LOG (${logs.length})`),
      el('button', {
        className: 'btn btn-sm',
        onClick: async () => {
          const fresh = await fetchSmtpStatus();
          if (fresh) {
            st.smtpConfig = fresh.smtp;
            st.reminderLogs = fresh.logs || [];
            renderApp();
          }
        },
      }, 'Refresh Log')
    ),
    el('div', { className: 'table-wrap' },
      el('table', {},
        el('thead', {},
          el('tr', {},
            el('th', {}, 'Time'),
            el('th', {}, 'Channel'),
            el('th', {}, 'Invoice'),
            el('th', {}, 'Client'),
            el('th', {}, 'Recipient'),
            el('th', {}, 'Status')
          )
        ),
        el('tbody', {},
          ...(logs.length
            ? logs.slice(0, 20).map((lg) => {
                const ok = lg.status === 'SENT' || lg.status === 'OPENED';
                return el('tr', {},
                  el('td', { style: { fontSize: '11.5px', whiteSpace: 'nowrap' } }, new Date(lg.timestamp).toLocaleString([], { dateStyle: 'short', timeStyle: 'short' })),
                  el('td', { style: { fontSize: '11.5px', fontWeight: '600' } }, `${lg.channel} (${lg.mode})`),
                  el('td', { className: 'mono', style: { fontSize: '12px' } }, lg.invoiceNumber || '—'),
                  el('td', { style: { fontSize: '12px' } }, lg.clientName || '—'),
                  el('td', { className: 'mono', style: { fontSize: '11.5px' } }, lg.recipient || '—'),
                  el('td', {},
                    el('span', { className: `status-pill ${ok ? 'status-PAID' : 'status-OVERDUE'}` }, lg.status),
                    lg.error ? el('div', { style: { fontSize: '10.5px', color: '#b91c1c', marginTop: '2px' } }, lg.error) : null
                  )
                );
              })
            : [el('tr', {}, el('td', { colspan: '6', className: 'empty-state' }, 'No reminder dispatches logged on this PC yet.'))])
        )
      )
    )
  );

  return el('div', {}, kpiStrip, infoBanner, smtpCard, queueToolbar, queueTable, logCard);
}
