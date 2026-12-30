// Main Desktop Application Shell for B Square Windows Connected Server Companion (Zero innerHTML)

import {
  buildInvoiceMessage,
  clearNode,
  currentFinancialYear,
  downloadCsv,
  el,
  financialYearOptions,
  formatDisplayDate,
  formatInr,
  getUserRoleMeta,
  INDIAN_STATES,
  invoiceBalancePaise,
  invoiceFeeRevenuePaise,
  invoiceReimbursementPaise,
  isInvoiceOverdue,
  openWhatsAppWeb,
  RETAINER_FREQUENCIES,
  todayIso,
  USER_ROLES,
} from './utils.js';
import {
  completeRedirectSignIn,
  computeRolePermissions,
  deleteRetainer,
  generateInvoiceFromRetainer,
  getServerConfig,
  initFirebaseFromServer,
  loadAvailableWorkspaces,
  logReminderSent,
  removeTeamMember,
  saveFirmProfile,
  saveTeamMember,
  signInGoogle,
  signOutGoogle,
  subscribeWorkspace,
  SUPER_ADMIN_EMAIL,
  toggleRetainerActive,
  watchAuthState,
} from './firebase-sync.js';
import {
  openClientLedgerModal,
  openClientModal,
  openExpenseModal,
  openExpenseReviewModal,
  openInvoiceDetailModal,
  openInvoiceEditorModal,
  openRetainerModal,
  openTeamMemberModal,
} from './modals.js';
import {
  fetchSmtpStatus,
  logLocalReminderEvent,
  renderRemindersTab,
  runAutoDailyEmailCheck,
} from './reminders-tab.js';

const appState = {
  bootError: null,
  authError: null,
  ready: false,
  user: null,
  workspaces: [],
  activeWorkspace: null,
  tab: 'overview',
  firmProfile: null,
  clients: [],
  invoices: [],
  payments: [],
  expenses: [],
  retainers: [],
  teamMembers: [],
  lastSyncAt: null,
  invSearch: '',
  invStatus: 'ALL',
  invFy: '',
  clientSearch: '',
  expStatus: 'ALL',
  teamRoleFilter: 'ALL',
  remFilter: 'ALL_DUE',
  remTone: 'AUTO',
  smtpConfig: null,
  smtpDraft: null,
  reminderLogs: [],
  showSmtpSetup: false,
  sendingBulkReminders: false,
  autoEmailCheckedSession: false,
  unsubscribe: null,
  appVersion: { versionName: '1.2.9', versionCode: 13, releasedAt: '', releaseNotes: '' },
  updateConfig: { manifestUrl: '', autoUpdate: true, lastCheckedAt: '' },
  updateCheck: null,
  checkingUpdate: false,
  installingUpdate: false,
};

let toastTimer = null;
function showToast(message) {
  const root = document.getElementById('toast-root');
  if (!root) return;
  clearNode(root);
  root.appendChild(el('div', { className: 'toast-box' }, message));
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => clearNode(root), 3800);
}

function resolveWorkspaceRole() {
  const ws = appState.activeWorkspace;
  const userEmail = (appState.user?.email || '').trim().toLowerCase();
  if (!ws || ws.isPersonal || ws.ownerUid === appState.user?.uid || userEmail === SUPER_ADMIN_EMAIL) {
    return 'ADMIN';
  }
  const liveMember = appState.teamMembers.find(
    (m) => (m.memberKey || '').toLowerCase() === userEmail || (m.email || '').toLowerCase() === userEmail
  );
  if (liveMember) {
    return liveMember.active === false ? 'VIEWER' : (liveMember.role || ws.role || 'VIEWER');
  }
  return ws.role || 'ADMIN';
}

function getContext() {
  const ws = appState.activeWorkspace;
  return {
    ownerUid: ws?.ownerUid || appState.user?.uid,
    user: appState.user,
    perms: computeRolePermissions(resolveWorkspaceRole()),
    state: appState,
    toast: showToast,
  };
}

function getDueRetainers() {
  const today = todayIso();
  return appState.retainers.filter((r) => r.active !== false && r.nextRunDate && r.nextRunDate <= today);
}

function getDueReminders() {
  const today = todayIso();
  return appState.invoices.filter((inv) => {
    if (inv.status !== 'ISSUED' && inv.status !== 'PARTIALLY_PAID') return false;
    if (invoiceBalancePaise(inv) <= 0) return false;
    if (inv.reminderEnabled === false) return false;
    return inv.dueDate && inv.dueDate <= today;
  });
}

function exportRevenueCsv(fyFilter = '') {
  const rows = appState.invoices
    .filter((i) => i.status !== 'CANCELLED')
    .filter((i) => !fyFilter || i.financialYear === fyFilter)
    .sort((a, b) => (b.issueDate || '').localeCompare(a.issueDate || ''))
    .map((inv) => [
      inv.invoiceNumber,
      inv.issueDate,
      inv.dueDate,
      inv.financialYear || '',
      inv.clientName,
      inv.clientGstin || '',
      inv.taxMode,
      inv.status,
      (Number(inv.subtotalPaise || 0) / 100).toFixed(2),
      (Number(inv.cgstPaise || 0) / 100).toFixed(2),
      (Number(inv.sgstPaise || 0) / 100).toFixed(2),
      (Number(inv.igstPaise || 0) / 100).toFixed(2),
      (invoiceFeeRevenuePaise(inv) / 100).toFixed(2),
      (invoiceReimbursementPaise(inv) / 100).toFixed(2),
      (Number(inv.grandTotalPaise || 0) / 100).toFixed(2),
      (Number(inv.amountPaidPaise || 0) / 100).toFixed(2),
      (Number(inv.tdsDeductedPaise || 0) / 100).toFixed(2),
      (invoiceBalancePaise(inv) / 100).toFixed(2),
    ]);

  downloadCsv(
    `BSquare_Revenue_${(fyFilter || 'AllFY').replace(/[^A-Za-z0-9]/g, '_')}_${todayIso()}.csv`,
    [
      'Invoice No', 'Issue Date', 'Due Date', 'Financial Year', 'Client Name', 'Client GSTIN',
      'Tax Mode', 'Status', 'Taxable Fees (INR)', 'CGST (INR)', 'SGST (INR)', 'IGST (INR)',
      'Fee Revenue excl Reimb (INR)', 'Reimbursements Non-GST (INR)',
      'Grand Total (INR)', 'Received (INR)', 'TDS 194J (INR)', 'Balance Due (INR)',
    ],
    rows
  );
  showToast(`Exported ${rows.length} invoice(s) to Excel CSV.`);
}

async function saveLocalLaptopBackup() {
  const payload = {
    exportedAt: new Date().toISOString(),
    workspaceOwnerUid: appState.activeWorkspace?.ownerUid || '',
    firmProfile: appState.firmProfile,
    clients: appState.clients,
    invoices: appState.invoices,
    payments: appState.payments,
    expenses: appState.expenses,
    recurringRetainers: appState.retainers,
  };
  const res = await fetch('/api/export-backup', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Requested-With': 'BSquareDesktop',
    },
    body: JSON.stringify(payload),
  });
  const data = await res.json();
  if (!res.ok) throw new Error(data.error || 'Backup failed.');
  showToast(`Saved JSON backup to laptop: ${data.folder}/${data.fileName}`);
}

async function saveUpdateSettings(manifestUrl, autoUpdate) {
  const res = await fetch('/api/updates/config', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Requested-With': 'BSquareDesktop',
    },
    body: JSON.stringify({ manifestUrl, autoUpdate }),
  });
  const data = await res.json();
  if (!res.ok) throw new Error(data.error || 'Could not save update settings.');
  appState.updateConfig = data.config;
  renderApp();
  return data.config;
}

async function checkForAppUpdates(silent = false, overrideUrl = '') {
  if (appState.checkingUpdate) return null;
  const targetUrl = String(overrideUrl || appState.updateConfig?.manifestUrl || '').trim();
  appState.checkingUpdate = true;
  if (!silent) renderApp();
  try {
    const res = await fetch('/api/updates/check', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Requested-With': 'BSquareDesktop',
      },
      body: JSON.stringify({ manifestUrl: targetUrl }),
    });
    const data = await res.json().catch(() => ({}));
    if (res.status === 405) {
      throw new Error('An older B Square background server is still running. Please run Install-BSquare-Windows.bat once to restart it.');
    }
    if (!res.ok) throw new Error(data.error || 'Update check failed.');
    appState.updateCheck = data;
    if (data.checkedAt) appState.updateConfig.lastCheckedAt = data.checkedAt;
    if (!silent) {
      if (data.updateAvailable) {
        const from = data.sourceLabel ? ` (${data.sourceLabel})` : '';
        showToast(`New update v${data.latestVersionName} (Build ${data.latestVersionCode}) found${from}! Click Install Now.`);
      } else {
        showToast(data.message || `B Square Desktop is up to date (v${data.currentVersionName}).`);
      }
    }
    return data;
  } catch (err) {
    if (!silent) showToast(err.message || 'Could not check for updates.');
    return null;
  } finally {
    appState.checkingUpdate = false;
    renderApp();
  }
}

async function installAvailableUpdateNow() {
  if (appState.installingUpdate) return;
  appState.installingUpdate = true;
  renderApp();
  try {
    const detectedZipPath = appState.updateCheck?.detectedZipPath || '';
    const res = await fetch('/api/updates/apply', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Requested-With': 'BSquareDesktop',
      },
      body: JSON.stringify({ zipPath: detectedZipPath }),
    });
    const data = await res.json().catch(() => ({}));
    if (res.status === 405) {
      throw new Error('An older B Square background server is still running. Please run Install-BSquare-Windows.bat once to restart it.');
    }
    if (!res.ok) throw new Error(data.error || 'Unable to start updater.');
    showToast(data.message || 'Installing update and relaunching B Square Desktop...');
  } catch (err) {
    appState.installingUpdate = false;
    renderApp();
    showToast(err.message || 'Update failed to start.');
  }
}

async function installUpdateFromZipFile(file) {
  if (!file || appState.installingUpdate) return;
  if (!file.name.toLowerCase().endsWith('.zip')) {
    showToast('Please select a valid .zip update package (BSquare-Windows-App.zip).');
    return;
  }
  appState.installingUpdate = true;
  renderApp();
  showToast(`Uploading ${file.name} and installing update...`);
  try {
    const buf = await file.arrayBuffer();
    const res = await fetch('/api/updates/upload-zip', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/octet-stream',
        'X-Requested-With': 'BSquareDesktop',
      },
      body: buf,
    });
    const data = await res.json().catch(() => ({}));
    if (res.status === 405) {
      throw new Error('An older B Square background server is still running. Please run Install-BSquare-Windows.bat once to restart it.');
    }
    if (!res.ok) throw new Error(data.error || 'Could not install update from ZIP.');
    showToast(data.message || 'Installing update and relaunching B Square Desktop...');
  } catch (err) {
    appState.installingUpdate = false;
    renderApp();
    showToast(err.message || 'ZIP update failed.');
  }
}

function triggerZipUpdatePicker() {
  if (appState.installingUpdate) return;
  const input = document.createElement('input');
  input.type = 'file';
  input.accept = '.zip,application/zip';
  input.style.display = 'none';
  input.addEventListener('change', () => {
    const file = input.files?.[0];
    if (file) installUpdateFromZipFile(file);
    input.remove();
  });
  document.body.appendChild(input);
  input.click();
}

function renderSignInScreen() {
  const cfg = getServerConfig();
  const projectId = cfg?.firebase?.projectId || '';
  const currentHost = window.location.hostname || 'localhost';
  const authSettingsUrl = projectId
    ? `https://console.firebase.google.com/project/${encodeURIComponent(projectId)}/authentication/settings`
    : 'https://console.firebase.google.com/';
  const isUnauthorizedDomain = appState.authError?.code === 'auth/unauthorized-domain';

  const errorBanner = appState.authError
    ? el('div', {
        style: {
          marginTop: '14px',
          padding: '12px 14px',
          borderRadius: '10px',
          background: '#fef2f2',
          border: '1px solid #fecaca',
          color: '#991b1b',
          fontSize: '12px',
          textAlign: 'left',
          lineHeight: '1.5',
        },
      },
        el('div', { style: { fontWeight: '700', marginBottom: '4px' } },
          isUnauthorizedDomain
            ? `One-Time Setup Required: Authorize "${currentHost}" in Firebase`
            : 'Google Sign-In Error'
        ),
        isUnauthorizedDomain
          ? el('div', {},
              el('div', {}, `Your Firebase project (${projectId}) has not yet authorized "${currentHost}" for Windows desktop sign-in.`),
              el('div', { style: { marginTop: '6px' } }, '1. Open Firebase Console → Authentication → Settings → Authorized domains.'),
              el('div', {}, `2. Click "Add domain", enter ${currentHost} (and 127.0.0.1), then click Add.`),
              el('div', {}, '3. Click "Reload App" below (required to clear Firebase\'s cached domain list), then sign in again.'),
              el('div', { style: { marginTop: '10px', display: 'flex', gap: '8px', flexWrap: 'wrap' } },
                el('a', {
                  href: authSettingsUrl,
                  target: '_blank',
                  rel: 'noopener noreferrer',
                  className: 'btn btn-sm btn-primary',
                  style: { textDecoration: 'none' },
                }, 'Open Firebase Authorized Domains'),
                el('button', {
                  className: 'btn btn-sm',
                  onClick: () => window.location.reload(),
                }, 'Reload App'),
                currentHost === '127.0.0.1'
                  ? el('a', {
                      href: window.location.href.replace('://127.0.0.1', '://localhost'),
                      className: 'btn btn-sm',
                      style: { textDecoration: 'none' },
                    }, 'Switch to localhost')
                  : null
              )
            )
          : el('div', {}, appState.authError.message || 'Sign-in could not be completed.')
      )
    : null;

  return el('div', { className: 'auth-screen' },
    el('div', { className: 'auth-card' },
      el('div', { className: 'brand-badge-lg' }, 'B'),
      el('h1', { className: 'serif', style: { margin: '0', fontSize: '24px', color: '#0e2439' } }, 'B Square and Associates'),
      el('div', { className: 'auth-subtitle' }, 'Windows Connected Server Console'),
      el('p', { className: 'muted', style: { fontSize: '13px', marginTop: '14px', lineHeight: '1.5' } },
        'Sign in with the same Google account you use on the B Square Android app for instant real-time two-way sync.'
      ),
      el('div', { className: 'auth-features' },
        el('div', {}, '• Instant two-way sync: invoices, payments, clients, expenses & retainers'),
        el('div', {}, '• A4 branded PDF printing, Excel CSV exports & WhatsApp Web sharing'),
        el('div', {}, '• One-click local JSON backups saved directly on your Windows laptop')
      ),
      el('button', {
        className: 'btn btn-primary',
        style: { width: '100%', height: '46px', fontSize: '14px' },
        onClick: async (ev) => {
          const btn = ev.currentTarget;
          try {
            appState.authError = null;
            btn.disabled = true;
            await signInGoogle();
          } catch (err) {
            btn.disabled = false;
            appState.authError = {
              code: err?.code || '',
              message: err?.message || 'Google Sign-In cancelled or blocked by popup blocker.',
            };
            renderApp();
            showToast(appState.authError.message);
          }
        },
      }, 'Sign in with Google Account'),
      errorBanner,
      el('div', { className: 'muted', style: { fontSize: '11px', marginTop: '14px' } },
        projectId ? `Connected Cloud Project: ${projectId} • ${window.location.origin}` : `Local Server Ready • ${window.location.origin}`
      )
    )
  );
}

function renderOverviewTab(ctx) {
  const activeInvoices = appState.invoices.filter((i) => i.status !== 'CANCELLED' && i.status !== 'DRAFT');
  const totalBilled = activeInvoices.reduce((s, i) => s + Number(i.grandTotalPaise || 0), 0);
  const totalFeeRevenue = activeInvoices.reduce((s, i) => s + invoiceFeeRevenuePaise(i), 0);
  const totalReimbursements = activeInvoices.reduce((s, i) => s + invoiceReimbursementPaise(i), 0);
  const totalReceived = activeInvoices.reduce((s, i) => s + Number(i.amountPaidPaise || 0), 0);
  const totalTds = activeInvoices.reduce((s, i) => s + Number(i.tdsDeductedPaise || 0), 0);
  const totalPending = activeInvoices.reduce((s, i) => s + invoiceBalancePaise(i), 0);
  const overdueList = activeInvoices.filter((i) => isInvoiceOverdue(i));
  const pendingExp = appState.expenses.filter((e) => e.status === 'PENDING');
  const dueRetainers = getDueRetainers();
  const dueReminders = getDueReminders();
  const totalUsersCount = 1 + appState.teamMembers.length;
  const activeUsersCount = 1 + appState.teamMembers.filter((m) => m.active !== false).length;

  const openInvoices = appState.invoices
    .filter((i) => i.status !== 'PAID' && i.status !== 'CANCELLED')
    .sort((a, b) => (a.dueDate || '').localeCompare(b.dueDate || ''))
    .slice(0, 8);

  return el('div', {},
    el('div', { className: 'hero-card' },
      el('div', {},
        el('div', { className: 'hero-kicker' }, `${appState.firmProfile?.firmName || 'B Square and Associates'} • LIVE WINDOWS DESK`),
        el('h2', { className: 'serif', style: { margin: '6px 0 4px', fontSize: '24px' } }, 'Practice Billing & Real-Time Ledger'),
        el('div', { style: { fontSize: '12px', color: '#d6dfea' } },
          `Every change made here appears immediately on your Android phone • ${appState.clients.length} Clients • ${appState.invoices.length} Invoices • ${totalUsersCount} User(s)`
        )
      ),
      el('div', { className: 'hero-metrics' },
        el('div', {},
          el('div', { className: 'hero-kicker' }, 'Total Collected'),
          el('div', { className: 'hero-metric-val mono', style: { color: '#6ee7b7' } }, formatInr(totalReceived, false))
        ),
        el('div', {},
          el('div', { className: 'hero-kicker' }, 'Outstanding'),
          el('div', { className: 'hero-metric-val mono', style: { color: '#fcd34d' } }, formatInr(totalPending, false))
        )
      )
    ),
    appState.updateCheck?.updateAvailable
      ? el('div', { className: 'alert-banner alert-gold' },
          el('div', {},
            el('strong', {}, `Update Available: B Square v${appState.updateCheck.latestVersionName} (Build ${appState.updateCheck.latestVersionCode})`),
            el('div', { className: 'muted', style: { fontSize: '12px' } },
              appState.updateCheck.releaseNotes || 'A new synced Android + Windows release is ready.'
            )
          ),
          el('button', {
            className: 'btn btn-primary btn-sm',
            disabled: appState.installingUpdate,
            onClick: () => installAvailableUpdateNow(),
          }, appState.installingUpdate ? 'Updating...' : 'Install Update Now (1-Click)')
        )
      : null,
    dueRetainers.length
      ? el('div', { className: 'alert-banner alert-gold' },
          el('div', {},
            el('strong', {}, `${dueRetainers.length} Recurring Retainer(s) Ready to Bill Today`),
            el('div', { className: 'muted', style: { fontSize: '12px' } }, 'Generate draft or issued retainer invoices in one click.')
          ),
          el('button', { className: 'btn btn-primary btn-sm', onClick: () => switchTab('retainers') }, 'Open Retainers')
        )
      : null,
    pendingExp.length && ctx.perms.isAdmin
      ? el('div', { className: 'alert-banner alert-amber' },
          el('div', {},
            el('strong', {}, `${pendingExp.length} Expense(s) Awaiting Admin Approval`),
            el('div', { style: { fontSize: '12px' } }, 'Review and approve team expenses from your desktop.')
          ),
          el('button', { className: 'btn btn-sm', onClick: () => switchTab('expenses') }, 'Review Expenses')
        )
      : null,
    el('div', { className: 'kpi-grid' },
      el('div', { className: 'kpi-card' },
        el('div', { className: 'kpi-label' }, 'Total Billed'),
        el('div', { className: 'kpi-value mono' }, formatInr(totalBilled, false)),
        el('div', { className: 'kpi-sub' },
          totalReimbursements > 0
            ? `Fees: ${formatInr(totalFeeRevenue, false)} • Reimb. (Non-GST): ${formatInr(totalReimbursements, false)}`
            : `${activeInvoices.length} active invoice(s)`
        )
      ),
      el('div', { className: 'kpi-card' },
        el('div', { className: 'kpi-label' }, 'Received + TDS'),
        el('div', { className: 'kpi-value mono', style: { color: '#146c43' } }, formatInr(totalReceived + totalTds, false)),
        el('div', { className: 'kpi-sub' }, `TDS u/s 194J: ${formatInr(totalTds, false)}`)
      ),
      el('div', { className: 'kpi-card' },
        el('div', { className: 'kpi-label' }, 'Overdue Receivables'),
        el('div', { className: 'kpi-value mono', style: { color: overdueList.length ? '#b91c1c' : '#146c43' } },
          formatInr(overdueList.reduce((s, i) => s + invoiceBalancePaise(i), 0), false)
        ),
        el('div', { className: 'kpi-sub' }, `${overdueList.length} overdue bill(s)`)
      ),
      el('div', { className: 'kpi-card' },
        el('div', { className: 'kpi-label' }, 'Active Retainers'),
        el('div', { className: 'kpi-value mono' }, String(appState.retainers.filter((r) => r.active !== false).length)),
        el('div', { className: 'kpi-sub' }, `${dueRetainers.length} due for billing`)
      ),
      el('div', { className: 'kpi-card', style: { cursor: 'pointer' }, onClick: () => switchTab('team') },
        el('div', { className: 'kpi-label' }, 'Workspace Users'),
        el('div', { className: 'kpi-value mono' }, String(totalUsersCount)),
        el('div', { className: 'kpi-sub' }, `${activeUsersCount} active • Role: ${ctx.perms.label}`)
      )
    ),
    el('div', { className: 'card' },
      el('div', { className: 'card-header' },
        el('div', { style: { display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' } },
          el('h3', { className: 'card-title' }, `WORKSPACE USERS, ROLES & POWERS (${totalUsersCount})`),
          el('span', { className: `role-badge role-${ctx.perms.role}` }, `Your Role: ${ctx.perms.label}`)
        ),
        el('div', { style: { display: 'flex', gap: '8px', flexWrap: 'wrap' } },
          ctx.perms.canManageTeam
            ? el('button', { className: 'btn btn-primary btn-sm', onClick: () => openTeamMemberModal(ctx) }, '+ Add User')
            : null,
          el('button', { className: 'btn btn-sm', onClick: () => switchTab('team') }, 'View Roles & Powers')
        )
      ),
      el('div', { className: 'card-body' },
        el('div', { style: { marginBottom: '12px' } },
          el('div', { className: 'muted', style: { fontSize: '12px', marginBottom: '6px' } },
            `Signed in as ${appState.user?.email || 'Practice User'} (${ctx.perms.summary})`
          ),
          el('div', { className: 'power-list' },
            ...ctx.perms.powers.map((p) => el('span', { className: 'power-pill' }, `✓ ${p}`))
          )
        ),
        el('div', { className: 'table-wrap' },
          el('table', {},
            el('thead', {},
              el('tr', {},
                el('th', {}, 'User'),
                el('th', {}, 'Login Key'),
                el('th', {}, 'Status'),
                el('th', {}, 'Role'),
                el('th', {}, 'Assigned Powers')
              )
            ),
            el('tbody', {},
              el('tr', {},
                el('td', { style: { fontWeight: '700' } }, 'Workspace Owner (Primary Practice)'),
                el('td', { className: 'mono', style: { fontSize: '12px' } },
                  ctx.ownerUid === appState.user?.uid ? (appState.user?.email || 'Primary Account') : (appState.firmProfile?.email || 'Primary Account')
                ),
                el('td', {}, el('span', { className: 'status-pill status-ACTIVE' }, 'OWNER')),
                el('td', {}, el('span', { className: 'role-badge role-ADMIN' }, 'Admin')),
                el('td', { style: { fontSize: '12px' } }, getUserRoleMeta('ADMIN').summary)
              ),
              ...appState.teamMembers.map((m) => {
                const roleMeta = getUserRoleMeta(m.role);
                const isActive = m.active !== false;
                return el('tr', {},
                  el('td', { style: { fontWeight: '600' } }, m.displayName || m.memberKey),
                  el('td', { className: 'mono', style: { fontSize: '12px' } }, m.memberKey),
                  el('td', {},
                    el('span', { className: `status-pill ${isActive ? 'status-ACTIVE' : 'status-SUSPENDED'}` }, isActive ? 'ACTIVE' : 'SUSPENDED')
                  ),
                  el('td', {}, el('span', { className: `role-badge role-${roleMeta.value}` }, roleMeta.label)),
                  el('td', { style: { fontSize: '12px' } }, roleMeta.summary)
                );
              })
            )
          )
        )
      )
    ),
    dueReminders.length
      ? el('div', { className: 'card' },
          el('div', { className: 'card-header' },
            el('h3', { className: 'card-title' }, `PAYMENT REMINDERS DUE (${dueReminders.length})`),
            el('button', { className: 'btn btn-gold btn-sm', onClick: () => switchTab('reminders') }, 'Open Reminder Center')
          ),
          el('div', { className: 'table-wrap' },
            el('table', {},
              el('thead', {},
                el('tr', {},
                  el('th', {}, 'Invoice'),
                  el('th', {}, 'Client'),
                  el('th', {}, 'Due Date'),
                  el('th', { className: 'num-col' }, 'Balance'),
                  el('th', {}, 'Quick Follow-Up')
                )
              ),
              el('tbody', {},
                ...dueReminders.slice(0, 6).map((inv) => {
                  const client = appState.clients.find((c) => c.id === inv.clientId);
                  return el('tr', {},
                    el('td', { className: 'mono', style: { fontWeight: '600', cursor: 'pointer' }, onClick: () => openInvoiceDetailModal(ctx, inv) }, inv.invoiceNumber),
                    el('td', {}, inv.clientName),
                    el('td', { style: { color: '#b91c1c', fontWeight: '600' } }, formatDisplayDate(inv.dueDate)),
                    el('td', { className: 'num-col mono', style: { fontWeight: '700' } }, formatInr(invoiceBalancePaise(inv))),
                    el('td', {},
                      el('div', { style: { display: 'flex', gap: '6px' } },
                        el('button', {
                          className: 'btn btn-green btn-sm',
                          onClick: async () => {
                            openWhatsAppWeb(client?.phone || '', buildInvoiceMessage(appState.firmProfile, inv, client, true));
                            if (ctx.perms.canManageBilling) {
                              try { await logReminderSent(ctx.ownerUid, inv, client?.email || inv.clientEmail); } catch { /* noop */ }
                            }
                            const logs = await logLocalReminderEvent({
                              channel: 'WHATSAPP',
                              mode: 'MANUAL',
                              invoiceNumber: inv.invoiceNumber,
                              clientName: inv.clientName,
                              recipient: client?.phone || 'WhatsApp Picker',
                              tone: 'AUTO',
                              status: 'OPENED',
                            });
                            if (logs) appState.reminderLogs = logs;
                          },
                        }, 'WhatsApp'),
                        el('button', {
                          className: 'btn btn-sm',
                          onClick: () => openInvoiceDetailModal(ctx, inv),
                        }, 'Open')
                      )
                    )
                  );
                })
              )
            )
          )
        )
      : null,
    el('div', { className: 'card' },
      el('div', { className: 'card-header' },
        el('h3', { className: 'card-title' }, 'OPEN & RECENT INVOICES'),
        el('button', { className: 'btn btn-sm', onClick: () => switchTab('invoices') }, 'View All Invoices')
      ),
      el('div', { className: 'table-wrap' },
        el('table', {},
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Invoice No'),
              el('th', {}, 'Client'),
              el('th', {}, 'Due Date'),
              el('th', {}, 'Status'),
              el('th', { className: 'num-col' }, 'Total'),
              el('th', { className: 'num-col' }, 'Balance')
            )
          ),
          el('tbody', {},
            ...(openInvoices.length
              ? openInvoices.map((inv) => {
                  const st = isInvoiceOverdue(inv) ? 'OVERDUE' : inv.status;
                  return el('tr', { style: { cursor: 'pointer' }, onClick: () => openInvoiceDetailModal(ctx, inv) },
                    el('td', { className: 'mono', style: { fontWeight: '600' } }, inv.invoiceNumber),
                    el('td', {}, inv.clientName),
                    el('td', {}, formatDisplayDate(inv.dueDate)),
                    el('td', {}, el('span', { className: `status-pill status-${st}` }, st.replace('_', ' '))),
                    el('td', { className: 'num-col mono' }, formatInr(inv.grandTotalPaise)),
                    el('td', { className: 'num-col mono', style: { fontWeight: '700' } }, formatInr(invoiceBalancePaise(inv)))
                  );
                })
              : [el('tr', {}, el('td', { colspan: '6', className: 'empty-state' }, 'All invoices are settled! Create a new invoice to get started.'))])
          )
        )
      )
    )
  );
}

function renderInvoicesTab(ctx) {
  const q = appState.invSearch.trim().toLowerCase();
  const filtered = appState.invoices
    .filter((inv) => {
      if (appState.invFy && inv.financialYear !== appState.invFy) return false;
      const eff = isInvoiceOverdue(inv) ? 'OVERDUE' : inv.status;
      if (appState.invStatus !== 'ALL' && eff !== appState.invStatus) return false;
      if (!q) return true;
      return (inv.invoiceNumber || '').toLowerCase().includes(q) || (inv.clientName || '').toLowerCase().includes(q);
    })
    .sort((a, b) => (b.issueDate || '').localeCompare(a.issueDate || '') || (b.invoiceNumber || '').localeCompare(a.invoiceNumber || ''));

  const statuses = ['ALL', 'OVERDUE', 'ISSUED', 'PARTIALLY_PAID', 'PAID', 'DRAFT', 'CANCELLED'];

  return el('div', {},
    el('div', { className: 'toolbar' },
      el('input', {
        className: 'search-input',
        value: appState.invSearch,
        placeholder: 'Search invoice number or client name...',
        onInput: (ev) => { appState.invSearch = ev.target.value; renderApp(); },
      }),
      el('div', { style: { display: 'flex', gap: '8px', flexWrap: 'wrap' } },
        el('select', {
          className: 'select-input',
          onChange: (ev) => { appState.invFy = ev.target.value; renderApp(); },
        },
          el('option', { value: '', selected: appState.invFy === '' }, 'All FY'),
          ...financialYearOptions().map((fy) => el('option', { value: fy, selected: appState.invFy === fy }, fy))
        ),
        el('button', { className: 'btn', onClick: () => exportRevenueCsv(appState.invFy) }, 'Export Excel CSV'),
        ctx.perms.canManageBilling
          ? el('button', { className: 'btn btn-primary', onClick: () => openInvoiceEditorModal(ctx) }, '+ New Invoice')
          : null
      )
    ),
    el('div', { className: 'chip-row', style: { marginBottom: '14px' } },
      ...statuses.map((st) =>
        el('button', {
          className: `chip${appState.invStatus === st ? ' active' : ''}`,
          onClick: () => { appState.invStatus = st; renderApp(); },
        }, st.replace('_', ' '))
      )
    ),
    el('div', { className: 'card' },
      el('div', { className: 'table-wrap' },
        el('table', {},
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Invoice No'),
              el('th', {}, 'Client'),
              el('th', {}, 'Issued / Due'),
              el('th', {}, 'Status'),
              el('th', { className: 'num-col' }, 'Fees + Tax'),
              el('th', { className: 'num-col' }, 'Reimb. (Non-GST)'),
              el('th', { className: 'num-col' }, 'Grand Total'),
              el('th', { className: 'num-col' }, 'Balance'),
              el('th', {}, 'Actions')
            )
          ),
          el('tbody', {},
            ...(filtered.length
              ? filtered.map((inv) => {
                  const st = isInvoiceOverdue(inv) ? 'OVERDUE' : inv.status;
                  const reimb = invoiceReimbursementPaise(inv);
                  return el('tr', {},
                    el('td', { className: 'mono', style: { fontWeight: '700', cursor: 'pointer' }, onClick: () => openInvoiceDetailModal(ctx, inv) }, inv.invoiceNumber),
                    el('td', {}, inv.clientName, inv.financialYear ? el('div', { className: 'muted', style: { fontSize: '11px' } }, inv.financialYear) : null),
                    el('td', {}, formatDisplayDate(inv.issueDate), el('div', { className: 'muted', style: { fontSize: '11px' } }, `Due ${formatDisplayDate(inv.dueDate)}`)),
                    el('td', {}, el('span', { className: `status-pill status-${st}` }, st.replace('_', ' '))),
                    el('td', { className: 'num-col mono' }, formatInr(invoiceFeeRevenuePaise(inv))),
                    el('td', { className: 'num-col mono', style: reimb > 0 ? { color: '#8a641c', fontWeight: '600' } : { color: '#7b8794' } }, reimb > 0 ? formatInr(reimb) : '—'),
                    el('td', { className: 'num-col mono' }, formatInr(inv.grandTotalPaise)),
                    el('td', { className: 'num-col mono', style: { fontWeight: '700' } }, formatInr(invoiceBalancePaise(inv))),
                    el('td', {}, el('button', { className: 'btn btn-sm', onClick: () => openInvoiceDetailModal(ctx, inv) }, 'Open / Pay'))
                  );
                })
              : [el('tr', {}, el('td', { colspan: '9', className: 'empty-state' }, 'No matching invoices found.'))])
          )
        )
      )
    )
  );
}

function renderClientsTab(ctx) {
  const q = appState.clientSearch.trim().toLowerCase();
  const list = appState.clients
    .filter((c) => !q || (c.name || '').toLowerCase().includes(q) || (c.gstin || '').toLowerCase().includes(q) || (c.phone || '').includes(q))
    .sort((a, b) => (a.name || '').localeCompare(b.name || ''));

  return el('div', {},
    el('div', { className: 'toolbar' },
      el('input', {
        className: 'search-input',
        value: appState.clientSearch,
        placeholder: 'Search client name, GSTIN, or phone...',
        onInput: (ev) => { appState.clientSearch = ev.target.value; renderApp(); },
      }),
      ctx.perms.canManageBilling
        ? el('button', { className: 'btn btn-primary', onClick: () => openClientModal(ctx) }, '+ Add Client')
        : null
    ),
    el('div', { className: 'card' },
      el('div', { className: 'table-wrap' },
        el('table', {},
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Client Name'),
              el('th', {}, 'Contact'),
              el('th', {}, 'GSTIN / PAN'),
              el('th', { className: 'num-col' }, 'Total Billed'),
              el('th', { className: 'num-col' }, 'Balance Due'),
              el('th', {}, 'Ledger')
            )
          ),
          el('tbody', {},
            ...(list.length
              ? list.map((cl) => {
                  const invs = appState.invoices.filter((i) => i.clientId === cl.id && i.status !== 'CANCELLED' && i.status !== 'DRAFT');
                  const billed = invs.reduce((s, i) => s + Number(i.grandTotalPaise || 0), 0);
                  const due = invs.reduce((s, i) => s + invoiceBalancePaise(i), 0);
                  return el('tr', {},
                    el('td', { style: { fontWeight: '700', cursor: 'pointer' }, onClick: () => openClientLedgerModal(ctx, cl) },
                      cl.name,
                      el('div', { className: 'muted', style: { fontSize: '11px', fontWeight: '400' } }, `${cl.stateName || ''} • ${cl.entityType || ''}`)
                    ),
                    el('td', {}, cl.phone || '—', el('div', { className: 'muted', style: { fontSize: '11px' } }, cl.email || '')),
                    el('td', { className: 'mono', style: { fontSize: '12px' } }, cl.gstin || cl.pan || '—'),
                    el('td', { className: 'num-col mono' }, formatInr(billed, false)),
                    el('td', { className: 'num-col mono', style: { fontWeight: '700', color: due > 0 ? '#b91c1c' : '#146c43' } }, formatInr(due, false)),
                    el('td', {}, el('button', { className: 'btn btn-sm', onClick: () => openClientLedgerModal(ctx, cl) }, 'Statement'))
                  );
                })
              : [el('tr', {}, el('td', { colspan: '6', className: 'empty-state' }, 'No clients added yet.'))])
          )
        )
      )
    )
  );
}

function renderExpensesTab(ctx) {
  const list = appState.expenses
    .filter((e) => appState.expStatus === 'ALL' || e.status === appState.expStatus)
    .sort((a, b) => (b.expenseDate || '').localeCompare(a.expenseDate || ''));

  return el('div', {},
    el('div', { className: 'toolbar' },
      el('div', { className: 'chip-row' },
        ...['ALL', 'PENDING', 'APPROVED', 'REJECTED'].map((st) =>
          el('button', {
            className: `chip${appState.expStatus === st ? ' active' : ''}`,
            onClick: () => { appState.expStatus = st; renderApp(); },
          }, st)
        )
      ),
      ctx.perms.canSubmitExpense
        ? el('button', { className: 'btn btn-primary', onClick: () => openExpenseModal(ctx) }, '+ Log Expense')
        : null
    ),
    el('div', { className: 'card' },
      el('div', { className: 'table-wrap' },
        el('table', {},
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Date'),
              el('th', {}, 'Expense'),
              el('th', {}, 'Submitted By'),
              el('th', {}, 'Status'),
              el('th', { className: 'num-col' }, 'Amount'),
              el('th', {}, 'Actions')
            )
          ),
          el('tbody', {},
            ...(list.length
              ? list.map((exp) =>
                  el('tr', {},
                    el('td', {}, formatDisplayDate(exp.expenseDate)),
                    el('td', {},
                      el('div', { style: { fontWeight: '600' } }, exp.title),
                      el('div', { className: 'muted', style: { fontSize: '11px' } }, [exp.vendorName, exp.clientName].filter(Boolean).join(' • ') || exp.category)
                    ),
                    el('td', {}, exp.submittedByName || exp.submittedByEmail || '—'),
                    el('td', {}, el('span', { className: `status-pill status-${exp.status}` }, exp.status)),
                    el('td', { className: 'num-col mono', style: { fontWeight: '700' } }, formatInr(exp.amountPaise)),
                    el('td', {},
                      el('div', { style: { display: 'flex', gap: '6px' } },
                        exp.status === 'PENDING' && ctx.perms.isAdmin
                          ? el('button', { className: 'btn btn-green btn-sm', onClick: () => openExpenseReviewModal(ctx, exp) }, 'Review')
                          : null,
                        exp.status === 'PENDING' && (ctx.perms.isAdmin || exp.submittedByUid === ctx.user.uid)
                          ? el('button', { className: 'btn btn-sm', onClick: () => openExpenseModal(ctx, exp) }, 'Edit')
                          : null
                      )
                    )
                  )
                )
              : [el('tr', {}, el('td', { colspan: '6', className: 'empty-state' }, 'No expenses recorded yet.'))])
          )
        )
      )
    )
  );
}

function renderRetainersTab(ctx) {
  const dueList = getDueRetainers();
  const sorted = [...appState.retainers].sort((a, b) => (a.nextRunDate || '').localeCompare(b.nextRunDate || ''));

  return el('div', {},
    dueList.length && ctx.perms.canManageBilling
      ? el('div', { className: 'alert-banner alert-gold' },
          el('div', {},
            el('strong', {}, `${dueList.length} Retainer Schedule(s) Due Today`),
            el('div', { className: 'muted', style: { fontSize: '12px' } }, 'Generate draft bills in batch or issue individually below.')
          ),
          el('button', {
            className: 'btn btn-primary btn-sm',
            onClick: async (ev) => {
              const btn = ev.currentTarget;
              btn.disabled = true;
              let ok = 0;
              for (const r of dueList) {
                const cl = appState.clients.find((c) => c.id === r.clientId);
                if (!cl) continue;
                try {
                  await generateInvoiceFromRetainer(ctx.ownerUid, r, cl, appState.firmProfile, false);
                  ok++;
                } catch { /* skip single error */ }
              }
              btn.disabled = false;
              showToast(`Generated ${ok} draft invoice(s) and synced to mobile.`);
            },
          }, `Generate ${dueList.length} Due Draft(s)`)
        )
      : null,
    el('div', { className: 'toolbar' },
      el('div', { className: 'muted', style: { fontSize: '13px' } }, 'Automate monthly, quarterly, or annual CA retainer billing.'),
      ctx.perms.canManageBilling
        ? el('button', { className: 'btn btn-primary', onClick: () => openRetainerModal(ctx) }, '+ New Retainer')
        : null
    ),
    el('div', { className: 'card' },
      el('div', { className: 'table-wrap' },
        el('table', {},
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Retainer Title'),
              el('th', {}, 'Client'),
              el('th', {}, 'Frequency'),
              el('th', {}, 'Next Bill Date'),
              el('th', { className: 'num-col' }, 'Fee'),
              el('th', {}, 'Actions')
            )
          ),
          el('tbody', {},
            ...(sorted.length
              ? sorted.map((r) => {
                  const freq = RETAINER_FREQUENCIES.find((f) => f.value === r.frequency)?.label || r.frequency;
                  const isDue = r.active !== false && r.nextRunDate <= todayIso();
                  const client = appState.clients.find((c) => c.id === r.clientId);
                  return el('tr', {},
                    el('td', {},
                      el('div', { style: { fontWeight: '700' } }, r.title),
                      el('div', { className: 'muted', style: { fontSize: '11px' } }, `Generated ${r.generatedCount || 0} time(s) • ${r.active === false ? 'Paused' : 'Active'}`)
                    ),
                    el('td', {}, r.clientName),
                    el('td', {}, freq),
                    el('td', { style: { fontWeight: isDue ? '700' : '400', color: isDue ? '#b45309' : 'inherit' } }, formatDisplayDate(r.nextRunDate)),
                    el('td', { className: 'num-col mono', style: { fontWeight: '700' } }, formatInr(r.subtotalPaise, false)),
                    el('td', {},
                      ctx.perms.canManageBilling
                        ? el('div', { style: { display: 'flex', gap: '6px', flexWrap: 'wrap' } },
                            el('button', {
                              className: 'btn btn-sm',
                              onClick: async () => {
                                try {
                                  const no = await generateInvoiceFromRetainer(ctx.ownerUid, r, client, appState.firmProfile, false);
                                  showToast(`Draft ${no} created & synced.`);
                                } catch (err) { showToast(err.message || 'Generation failed.'); }
                              },
                            }, 'Draft Bill'),
                            el('button', {
                              className: 'btn btn-primary btn-sm',
                              onClick: async () => {
                                try {
                                  const no = await generateInvoiceFromRetainer(ctx.ownerUid, r, client, appState.firmProfile, true);
                                  showToast(`Invoice ${no} issued & synced.`);
                                } catch (err) { showToast(err.message || 'Generation failed.'); }
                              },
                            }, 'Issue Bill'),
                            el('button', {
                              className: 'btn btn-sm',
                              onClick: () => toggleRetainerActive(ctx.ownerUid, r.id, r.active === false),
                            }, r.active === false ? 'Resume' : 'Pause'),
                            el('button', { className: 'btn btn-sm', onClick: () => openRetainerModal(ctx, r) }, 'Edit'),
                            el('button', {
                              className: 'btn btn-danger btn-sm',
                              onClick: async () => {
                                if (!window.confirm(`Delete retainer "${r.title}"?`)) return;
                                await deleteRetainer(ctx.ownerUid, r.id);
                                showToast('Retainer deleted.');
                              },
                            }, 'Delete')
                          )
                        : el('span', { className: 'muted' }, 'View only')
                    )
                  );
                })
              : [el('tr', {}, el('td', { colspan: '6', className: 'empty-state' }, 'No recurring retainer schedules yet.'))])
          )
        )
      )
    )
  );
}

function renderTeamTab(ctx) {
  const members = [...appState.teamMembers].sort((a, b) =>
    (a.displayName || a.memberKey || '').localeCompare(b.displayName || b.memberKey || '')
  );
  const filteredMembers = members.filter((m) =>
    appState.teamRoleFilter === 'ALL' || String(m.role || 'VIEWER').toUpperCase() === appState.teamRoleFilter
  );

  const totalUsersCount = 1 + members.length;
  const activeMembersCount = members.filter((m) => m.active !== false).length;
  const suspendedMembersCount = members.length - activeMembersCount;
  const adminCount = 1 + members.filter((m) => m.active !== false && String(m.role || '').toUpperCase() === 'ADMIN').length;
  const ownerMeta = getUserRoleMeta('ADMIN');
  const ownerEmail = ctx.ownerUid === appState.user?.uid
    ? (appState.user?.email || appState.firmProfile?.email || 'Primary Firm Account')
    : (appState.firmProfile?.email || `Workspace Owner (${String(ctx.ownerUid || '').slice(0, 8)}...)`);

  const matrixCols = [
    { key: 'manageTeam', label: 'Manage Users' },
    { key: 'firmSettings', label: 'Firm Settings' },
    { key: 'approveExpenses', label: 'Approve Exp.' },
    { key: 'recordPayments', label: 'Payments & TDS' },
    { key: 'manageBilling', label: 'Bills & Clients' },
    { key: 'submitExpenses', label: 'Log Expenses' },
  ];

  return el('div', {},
    el('div', { className: 'alert-banner alert-gold' },
      el('div', {},
        el('strong', {}, 'Multi-User Role & Power Access Control (Synced with Android)'),
        el('div', { style: { fontSize: '12px', marginTop: '3px', lineHeight: '1.5' } },
          ctx.perms.canManageTeam
            ? 'Add accountants, managers, staff, viewers, or co-admins by their Google email or OTP phone. Changes made here or on Android apply immediately across all devices.'
            : `You are signed in as ${ctx.perms.label}. Below is the complete team directory and each role's powers. Only Admins can add, suspend, or change user roles.`
        )
      ),
      ctx.perms.canManageTeam
        ? el('button', { className: 'btn btn-primary btn-sm', onClick: () => openTeamMemberModal(ctx) }, '+ Add Workspace User')
        : el('span', { className: `role-badge role-${ctx.perms.role}` }, `Your Role: ${ctx.perms.label}`)
    ),
    el('div', { className: 'kpi-grid' },
      el('div', { className: 'kpi-card' },
        el('div', { className: 'kpi-label' }, 'Total Users'),
        el('div', { className: 'kpi-value mono' }, String(totalUsersCount)),
        el('div', { className: 'kpi-sub' }, `1 Owner + ${members.length} Team Member(s)`)
      ),
      el('div', { className: 'kpi-card' },
        el('div', { className: 'kpi-label' }, 'Active Access'),
        el('div', { className: 'kpi-value mono', style: { color: '#146c43' } }, String(1 + activeMembersCount)),
        el('div', { className: 'kpi-sub' }, 'Users currently permitted to sync')
      ),
      el('div', { className: 'kpi-card' },
        el('div', { className: 'kpi-label' }, 'Admins (Full Power)'),
        el('div', { className: 'kpi-value mono' }, String(adminCount)),
        el('div', { className: 'kpi-sub' }, 'Owner + active Admin members')
      ),
      el('div', { className: 'kpi-card' },
        el('div', { className: 'kpi-label' }, 'Suspended'),
        el('div', { className: 'kpi-value mono', style: { color: suspendedMembersCount ? '#b91c1c' : '#526173' } }, String(suspendedMembersCount)),
        el('div', { className: 'kpi-sub' }, suspendedMembersCount ? 'Paused accounts' : 'All members active')
      )
    ),
    el('div', { className: 'owner-card' },
      el('div', { style: { display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '12px', flexWrap: 'wrap', marginBottom: '10px' } },
        el('div', {},
          el('div', { className: 'hero-kicker', style: { color: '#7c5815' } }, 'PRIMARY WORKSPACE OWNER'),
          el('div', { style: { fontSize: '16px', fontWeight: '700', color: '#0e2439', marginTop: '2px' } },
            appState.firmProfile?.partnerName || 'Workspace Owner'
          ),
          el('div', { className: 'mono muted', style: { fontSize: '12px', marginTop: '2px' } }, ownerEmail)
        ),
        el('div', { style: { display: 'flex', gap: '8px', alignItems: 'center' } },
          el('span', { className: 'status-pill status-ACTIVE' }, 'PRIMARY OWNER'),
          el('span', { className: 'role-badge role-ADMIN' }, 'Admin')
        )
      ),
      el('div', { className: 'power-list' },
        ...ownerMeta.powers.map((p) => el('span', { className: 'power-pill' }, `✓ ${p}`))
      )
    ),
    el('div', { className: 'toolbar' },
      el('div', { style: { display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' } },
        el('strong', { style: { fontSize: '13px', color: '#0e2439' } }, `ASSIGNED TEAM MEMBERS (${members.length})`),
        el('div', { className: 'chip-row' },
          ...['ALL', ...USER_ROLES.map((r) => r.value)].map((rk) =>
            el('button', {
              className: `chip${appState.teamRoleFilter === rk ? ' active' : ''}`,
              onClick: () => { appState.teamRoleFilter = rk; renderApp(); },
            }, rk === 'ALL' ? `All (${members.length})` : `${getUserRoleMeta(rk).label} (${members.filter((m) => (m.role || 'VIEWER') === rk).length})`)
          )
        )
      ),
      ctx.perms.canManageTeam
        ? el('button', { className: 'btn btn-primary', onClick: () => openTeamMemberModal(ctx) }, '+ Add User')
        : null
    ),
    el('div', { className: 'card' },
      el('div', { className: 'table-wrap' },
        el('table', {},
          el('thead', {},
            el('tr', {},
              el('th', {}, 'User'),
              el('th', {}, 'Login Email / Phone'),
              el('th', {}, 'Status'),
              el('th', {}, 'Role'),
              el('th', {}, 'Powers & Capabilities'),
              ctx.perms.canManageTeam ? el('th', {}, 'Actions') : null
            )
          ),
          el('tbody', {},
            ...(filteredMembers.length
              ? filteredMembers.map((m) => {
                  const roleMeta = getUserRoleMeta(m.role);
                  const isActive = m.active !== false;
                  const isSelf = (appState.user?.email || '').trim().toLowerCase() === (m.memberKey || '').toLowerCase();
                  return el('tr', {},
                    el('td', {},
                      el('div', { style: { fontWeight: '700' } },
                        m.displayName || 'Team Member',
                        isSelf ? el('span', { className: 'badge badge-issued', style: { marginLeft: '6px', padding: '2px 7px', fontSize: '10px' } }, 'YOU') : null
                      ),
                      el('div', { className: 'muted', style: { fontSize: '11px' } },
                        m.memberKey?.startsWith('+') ? 'Mobile OTP Login' : 'Google Account Login'
                      )
                    ),
                    el('td', { className: 'mono', style: { fontSize: '12px' } },
                      m.memberKey,
                      m.phone && m.email && m.memberKey !== m.phone
                        ? el('div', { className: 'muted', style: { fontSize: '11px' } }, m.phone)
                        : null
                    ),
                    el('td', {},
                      el('span', { className: `status-pill ${isActive ? 'status-ACTIVE' : 'status-SUSPENDED'}` }, isActive ? 'ACTIVE ACCESS' : 'SUSPENDED')
                    ),
                    el('td', {}, el('span', { className: `role-badge role-${roleMeta.value}` }, roleMeta.label)),
                    el('td', { style: { minWidth: '280px' } },
                      el('div', { className: 'power-list' },
                        ...roleMeta.powers.map((p) => el('span', { className: 'power-pill' }, `✓ ${p}`))
                      )
                    ),
                    ctx.perms.canManageTeam
                      ? el('td', {},
                          el('div', { style: { display: 'flex', gap: '6px', flexWrap: 'wrap' } },
                            el('button', {
                              className: 'btn btn-sm',
                              onClick: async (ev) => {
                                const btn = ev.currentTarget;
                                try {
                                  btn.disabled = true;
                                  await saveTeamMember(
                                    ctx.ownerUid,
                                    ctx.user,
                                    appState.firmProfile,
                                    {
                                      displayName: m.displayName || m.memberKey,
                                      email: m.email || '',
                                      phone: m.phone || '',
                                      role: roleMeta.value,
                                      active: !isActive,
                                    },
                                    m.memberKey
                                  );
                                  showToast(`${m.displayName || m.memberKey} ${isActive ? 'suspended' : 'activated'}.`);
                                } catch (err) {
                                  showToast(err.message || 'Could not update status.');
                                } finally {
                                  btn.disabled = false;
                                }
                              },
                            }, isActive ? 'Suspend' : 'Activate'),
                            el('button', {
                              className: 'btn btn-sm',
                              onClick: () => openTeamMemberModal(ctx, m),
                            }, 'Edit Role'),
                            el('button', {
                              className: 'btn btn-danger btn-sm',
                              onClick: async () => {
                                if (!window.confirm(`Revoke access for ${m.displayName || m.memberKey} (${m.memberKey})?`)) return;
                                try {
                                  await removeTeamMember(ctx.ownerUid, m.memberKey);
                                  showToast(`Removed ${m.displayName || m.memberKey} from workspace.`);
                                } catch (err) {
                                  showToast(err.message || 'Could not remove user.');
                                }
                              },
                            }, 'Remove')
                          )
                        )
                      : null
                  );
                })
              : [
                  el('tr', {},
                    el('td', { colspan: ctx.perms.canManageTeam ? '6' : '5', className: 'empty-state' },
                      members.length
                        ? 'No team members match this role filter.'
                        : 'No additional team members added yet. Only the Primary Workspace Owner currently has access.'
                    )
                  ),
                ])
          )
        )
      )
    ),
    el('div', { className: 'card' },
      el('div', { className: 'card-header' },
        el('h3', { className: 'card-title' }, 'ROLE PERMISSIONS & POWERS MATRIX'),
        el('span', { className: 'muted', style: { fontSize: '12px' } }, 'Enforced across Windows Desk, Android App & Cloud Security Rules')
      ),
      el('div', { className: 'table-wrap' },
        el('table', {},
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Role'),
              el('th', {}, 'Summary of Authority'),
              ...matrixCols.map((c) => el('th', { style: { textAlign: 'center' } }, c.label))
            )
          ),
          el('tbody', {},
            ...USER_ROLES.map((role) =>
              el('tr', {},
                el('td', {}, el('span', { className: `role-badge role-${role.value}` }, role.label)),
                el('td', { style: { fontSize: '12px' } }, role.summary),
                ...matrixCols.map((c) =>
                  el('td', {
                    style: { textAlign: 'center' },
                    className: role.capabilities[c.key] ? 'perm-yes' : 'perm-no',
                  }, role.capabilities[c.key] ? '✓ Yes' : '—')
                )
              )
            )
          )
        )
      )
    )
  );
}

function renderFirmTab(ctx) {
  const f = appState.firmProfile || {};
  const ro = !ctx.perms.isAdmin;

  const firmNameIn = el('input', { className: 'field-input', value: f.firmName || '', disabled: ro });
  const subIn = el('input', { className: 'field-input', value: f.subtitle || '', disabled: ro });
  const partnerIn = el('input', { className: 'field-input', value: f.partnerName || '', disabled: ro });
  const emailIn = el('input', { className: 'field-input', value: f.email || '', disabled: ro });
  const phoneIn = el('input', { className: 'field-input', value: f.phone || '', disabled: ro });
  const gstCheck = el('input', { type: 'checkbox', checked: Boolean(f.gstEnabled), disabled: ro });
  const gstinIn = el('input', { className: 'field-input mono', value: f.gstin || '', disabled: ro });
  const panIn = el('input', { className: 'field-input mono', value: f.pan || '', disabled: ro });
  const stateSel = el('select', { className: 'select-input', disabled: ro },
    ...INDIAN_STATES.map((s) => el('option', { value: s.code, selected: (f.stateCode || '33') === s.code }, `${s.name} (${s.code})`))
  );
  const addressIn = el('textarea', { className: 'field-textarea', disabled: ro }, f.address || '');
  const bankIn = el('input', { className: 'field-input', value: f.bankName || '', disabled: ro });
  const accIn = el('input', { className: 'field-input mono', value: f.accountNo || '', disabled: ro });
  const ifscIn = el('input', { className: 'field-input mono', value: f.ifscCode || '', disabled: ro });
  const upiIn = el('input', { className: 'field-input mono', value: f.upiId || '', disabled: ro });
  const prefixIn = el('input', { className: 'field-input mono', value: f.invoicePrefix || 'BSA/26-27/', disabled: ro });
  const nextNoIn = el('input', { className: 'field-input mono', type: 'number', min: '1', value: String(f.nextInvoiceNumber || 1), disabled: ro });
  const termsIn = el('textarea', { className: 'field-textarea', disabled: ro }, f.defaultPaymentTerms || '');

  const field = (lbl, inp, full = false) => el('div', { className: full ? 'field field-full' : 'field' }, el('label', {}, lbl), inp);

  const ver = appState.appVersion || { versionName: '1.2.8', versionCode: 12 };
  const updCfg = appState.updateConfig || { manifestUrl: '', autoUpdate: true, lastCheckedAt: '' };
  const manifestUrlIn = el('input', {
    className: 'field-input mono',
    placeholder: 'Optional: https://github.com/your-user/your-repo  OR  C:\\Users\\You\\OneDrive\\BSquare-Updates',
    value: updCfg.manifestUrl || '',
  });
  const autoUpdCheck = el('input', { type: 'checkbox', checked: updCfg.autoUpdate !== false });

  return el('div', {},
    el('div', { className: 'card' },
      el('div', { className: 'card-header' },
        el('h3', { className: 'card-title' }, 'APP VERSION & AUTOMATIC UPDATES (SYNCED WITH ANDROID)'),
        el('span', { className: 'badge badge-issued mono' }, `v${ver.versionName} • Build ${ver.versionCode}`)
      ),
      el('div', { className: 'card-body' },
        el('div', { className: 'muted', style: { fontSize: '12px', marginBottom: '12px', lineHeight: '1.5' } },
          'Check for Updates automatically scans your Downloads & Desktop for any newer BSquare-Windows-App.zip — or click "Install from ZIP File" to pick an update package directly. For hands-free cloud updates, paste your optional GitHub repository URL or OneDrive / Google Drive sync folder below.'
        ),
        el('div', { className: 'form-grid', style: { marginBottom: '12px' } },
          el('div', { className: 'field field-full' },
            el('label', {}, 'Optional Cloud Update Source (GitHub Repo URL, HTTPS release-manifest.json URL, or Local Sync Folder)'),
            manifestUrlIn
          ),
          el('div', { className: 'field field-full' },
            el('label', { style: { display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer' } },
              autoUpdCheck,
              'Automatically install newer verified updates on app launch'
            )
          )
        ),
        el('div', { style: { display: 'flex', gap: '10px', flexWrap: 'wrap', alignItems: 'center' } },
          el('button', {
            className: 'btn btn-primary btn-sm',
            disabled: appState.checkingUpdate || appState.installingUpdate,
            onClick: () => checkForAppUpdates(false, manifestUrlIn.value),
          }, appState.checkingUpdate ? 'Checking...' : 'Check for Updates'),
          el('button', {
            className: 'btn btn-sm',
            disabled: appState.installingUpdate,
            onClick: () => triggerZipUpdatePicker(),
          }, appState.installingUpdate ? 'Installing ZIP...' : 'Install from ZIP File (.zip)'),
          el('button', {
            className: 'btn btn-sm',
            onClick: async (ev) => {
              const btn = ev.currentTarget;
              try {
                btn.disabled = true;
                const saved = await saveUpdateSettings(manifestUrlIn.value, autoUpdCheck.checked);
                manifestUrlIn.value = saved.manifestUrl || '';
                showToast('Automatic update settings saved.');
                await checkForAppUpdates(false, saved.manifestUrl);
              } catch (err) {
                showToast(err.message || 'Could not save update source.');
              } finally {
                btn.disabled = false;
              }
            },
          }, 'Save Source & Check'),
          appState.updateCheck?.updateAvailable
            ? el('button', {
                className: 'btn btn-gold btn-sm',
                disabled: appState.installingUpdate,
                onClick: () => installAvailableUpdateNow(),
              }, appState.installingUpdate
                ? 'Installing Update...'
                : `Install v${appState.updateCheck.latestVersionName} Now (1-Click)`)
            : null
        ),
        appState.updateCheck
          ? el('div', { className: 'muted', style: { fontSize: '12px', marginTop: '10px' } },
              appState.updateCheck.updateAvailable
                ? `Update ready: v${appState.updateCheck.latestVersionName} (Build ${appState.updateCheck.latestVersionCode}) — ${appState.updateCheck.releaseNotes || appState.updateCheck.sourceLabel || 'Verified release.'}`
                : (appState.updateCheck.message || `Up to date on v${ver.versionName} (Build ${ver.versionCode}).`)
            )
          : null
      )
    ),
    el('div', { className: 'card' },
      el('div', { className: 'card-header' },
        el('h3', { className: 'card-title' }, 'WINDOWS LAPTOP BACKUP & EXPORTS'),
        el('span', { className: 'muted', style: { fontSize: '12px' } }, 'Saved straight into windows-companion/backups/ on this PC')
      ),
      el('div', { className: 'card-body', style: { display: 'flex', gap: '10px', flexWrap: 'wrap' } },
        el('button', {
          className: 'btn btn-primary',
          onClick: async (ev) => {
            const btn = ev.currentTarget;
            try { btn.disabled = true; await saveLocalLaptopBackup(); }
            catch (err) { showToast(err.message || 'Backup failed.'); }
            finally { btn.disabled = false; }
          },
        }, 'Save Local Laptop Backup (.json)'),
        el('button', { className: 'btn', onClick: () => exportRevenueCsv('') }, 'Export Full Revenue Excel CSV'),
        el('button', { className: 'btn', onClick: () => exportRevenueCsv(currentFinancialYear()) }, `Export ${currentFinancialYear()} CSV`)
      )
    ),
    el('div', { className: 'card' },
      el('div', { className: 'card-header' },
        el('h3', { className: 'card-title' }, 'FIRM PROFILE & BILLING SETTINGS (SYNCED WITH ANDROID)'),
        ctx.perms.isAdmin
          ? el('button', {
              className: 'btn btn-primary btn-sm',
              onClick: async (ev) => {
                const btn = ev.currentTarget;
                try {
                  btn.disabled = true;
                  const st = INDIAN_STATES.find((s) => s.code === stateSel.value) || { code: '33', name: 'Tamil Nadu' };
                  await saveFirmProfile(ctx.ownerUid, {
                    ...f,
                    firmName: firmNameIn.value,
                    subtitle: subIn.value,
                    partnerName: partnerIn.value,
                    email: emailIn.value,
                    phone: phoneIn.value,
                    gstEnabled: gstCheck.checked,
                    gstin: gstinIn.value,
                    pan: panIn.value,
                    stateCode: st.code,
                    stateName: st.name,
                    address: addressIn.value,
                    bankName: bankIn.value,
                    accountNo: accIn.value,
                    ifscCode: ifscIn.value,
                    upiId: upiIn.value,
                    invoicePrefix: prefixIn.value,
                    nextInvoiceNumber: Number(nextNoIn.value || 1),
                    defaultPaymentTerms: termsIn.value,
                  }, f);
                  showToast('Firm settings saved & synced to Android.');
                } catch (err) {
                  showToast(err.message || 'Could not save settings.');
                } finally {
                  btn.disabled = false;
                }
              },
            }, 'Save Settings')
          : el('span', { className: 'muted', style: { fontSize: '12px' } }, 'Admin role required to edit')
      ),
      el('div', { className: 'card-body' },
        el('div', { className: 'form-grid' },
          field('Firm Name', firmNameIn),
          field('Subtitle / Tagline', subIn),
          field('Authorized Signatory', partnerIn),
          field('Header / Official Email', emailIn),
          field('Office Phone', phoneIn),
          field('Home State', stateSel),
          el('div', { className: 'field field-full' },
            el('label', { style: { display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer' } },
              gstCheck,
              'GST Registered Practice (Enable CGST / SGST / IGST Tax Invoices)'
            )
          ),
          field('Firm GSTIN', gstinIn),
          field('Firm PAN', panIn),
          field('Office Address', addressIn, true),
          field('Bank Name', bankIn),
          field('Account Number', accIn),
          field('IFSC Code', ifscIn),
          field('UPI ID (Dynamic QR on Invoices)', upiIn),
          field('Invoice Serial Prefix', prefixIn),
          field('Next Invoice Number', nextNoIn),
          field('Default Payment Terms', termsIn, true)
        )
      )
    )
  );
}

function renderAboutTab(ctx) {
  const cfg = getServerConfig();
  const ver = appState.appVersion || { versionName: '1.2.8', versionCode: 12, releasedAt: '', releaseNotes: '' };
  const updCfg = appState.updateConfig || { manifestUrl: '', autoUpdate: true, lastCheckedAt: '' };
  const manifestUrlIn = el('input', {
    className: 'field-input mono',
    placeholder: 'Optional: https://github.com/your-user/your-repo  OR  C:\\Users\\You\\OneDrive\\BSquare-Updates',
    value: updCfg.manifestUrl || '',
  });
  const autoUpdCheck = el('input', { type: 'checkbox', checked: updCfg.autoUpdate !== false });

  const infoRow = (label, value) =>
    el('div', {
      style: {
        display: 'flex',
        justifyContent: 'space-between',
        gap: '12px',
        padding: '10px 0',
        borderBottom: '1px solid var(--border)',
        fontSize: '13px',
      },
    },
      el('span', { className: 'muted' }, label),
      el('span', { style: { fontWeight: '600', textAlign: 'right' } }, value)
    );

  return el('div', {},
    el('div', { className: 'hero-card' },
      el('div', { style: { display: 'flex', alignItems: 'center', gap: '16px' } },
        el('img', {
          src: '/icon-64.png?v=4',
          alt: 'B Square Emblem',
          style: { width: '56px', height: '56px', borderRadius: '12px', flexShrink: '0' },
        }),
        el('div', {},
          el('div', { className: 'hero-kicker' }, 'B SQUARE AND ASSOCIATES • OFFICIAL DESKTOP CONSOLE'),
          el('h2', { className: 'serif', style: { margin: '4px 0', fontSize: '22px' } }, 'B Square Billing Suite'),
          el('div', { style: { fontSize: '12px', color: '#d6dfea' } },
            `Tax & Management Services • Synced Release v${ver.versionName} (Build ${ver.versionCode})`
          )
        )
      ),
      el('div', { style: { display: 'flex', gap: '8px', alignItems: 'center', flexWrap: 'wrap' } },
        appState.updateCheck?.updateAvailable
          ? el('button', {
              className: 'btn btn-gold',
              disabled: appState.installingUpdate,
              onClick: () => installAvailableUpdateNow(),
            }, appState.installingUpdate
              ? 'Installing Update...'
              : `Install v${appState.updateCheck.latestVersionName} Now`)
          : el('button', {
              className: 'btn btn-gold',
              disabled: appState.checkingUpdate || appState.installingUpdate,
              onClick: () => checkForAppUpdates(false, manifestUrlIn.value),
            }, appState.checkingUpdate ? 'Checking...' : 'Check for Updates'),
        el('button', {
          className: 'btn btn-sm',
          style: { background: 'rgba(255,255,255,0.14)', color: '#fff', borderColor: 'rgba(255,255,255,0.28)' },
          disabled: appState.installingUpdate,
          onClick: () => triggerZipUpdatePicker(),
        }, appState.installingUpdate ? 'Installing...' : 'Install from ZIP')
      )
    ),
    el('div', { className: 'card' },
      el('div', { className: 'card-header' },
        el('h3', { className: 'card-title' }, 'ONE-CLICK SOFTWARE UPDATES'),
        el('span', { className: 'badge badge-issued mono' }, `Installed: v${ver.versionName} (Build ${ver.versionCode})`)
      ),
      el('div', { className: 'card-body' },
        el('div', { className: 'muted', style: { fontSize: '12px', marginBottom: '12px', lineHeight: '1.55' } },
          'Click "Check for Updates" to automatically scan your Downloads & Desktop for any newer BSquare-Windows-App.zip, or click "Install from ZIP File" to upgrade straight from a downloaded ZIP without any setup. For hands-free cloud auto-updates on launch, optionally paste your GitHub repository URL or synced OneDrive / Google Drive folder below.'
        ),
        el('div', { className: 'form-grid', style: { marginBottom: '12px' } },
          el('div', { className: 'field field-full' },
            el('label', {}, 'Optional Cloud Update Source (GitHub Repo URL, HTTPS release-manifest.json URL, or Local Sync Folder)'),
            manifestUrlIn
          ),
          el('div', { className: 'field field-full' },
            el('label', { style: { display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer' } },
              autoUpdCheck,
              'Automatically install newer verified updates when launching the Windows app'
            )
          )
        ),
        el('div', { style: { display: 'flex', gap: '10px', flexWrap: 'wrap', alignItems: 'center' } },
          el('button', {
            className: 'btn btn-primary btn-sm',
            disabled: appState.checkingUpdate || appState.installingUpdate,
            onClick: () => checkForAppUpdates(false, manifestUrlIn.value),
          }, appState.checkingUpdate ? 'Checking...' : 'Check for Updates'),
          el('button', {
            className: 'btn btn-sm',
            disabled: appState.installingUpdate,
            onClick: () => triggerZipUpdatePicker(),
          }, appState.installingUpdate ? 'Installing ZIP...' : 'Install from ZIP File (.zip)'),
          el('button', {
            className: 'btn btn-sm',
            onClick: async (ev) => {
              const btn = ev.currentTarget;
              try {
                btn.disabled = true;
                const saved = await saveUpdateSettings(manifestUrlIn.value, autoUpdCheck.checked);
                manifestUrlIn.value = saved.manifestUrl || '';
                showToast('Update settings saved.');
                await checkForAppUpdates(false, saved.manifestUrl);
              } catch (err) {
                showToast(err.message || 'Could not save update source.');
              } finally {
                btn.disabled = false;
              }
            },
          }, 'Save Source & Check'),
          appState.updateCheck?.updateAvailable
            ? el('button', {
                className: 'btn btn-gold btn-sm',
                disabled: appState.installingUpdate,
                onClick: () => installAvailableUpdateNow(),
              }, appState.installingUpdate
                ? 'Installing Update...'
                : `Install v${appState.updateCheck.latestVersionName} Now (1-Click)`)
            : null
        ),
        appState.updateCheck
          ? el('div', { className: 'muted', style: { fontSize: '12px', marginTop: '10px', lineHeight: '1.5' } },
              appState.updateCheck.updateAvailable
                ? `Update ready: v${appState.updateCheck.latestVersionName} (Build ${appState.updateCheck.latestVersionCode}) — ${appState.updateCheck.releaseNotes || appState.updateCheck.sourceLabel || 'Verified release.'}`
                : (appState.updateCheck.message || `Your Windows app is up to date on v${ver.versionName} (Build ${ver.versionCode}).`)
            )
          : null,
        ver.releaseNotes
          ? el('div', {
              style: {
                marginTop: '12px',
                padding: '10px 12px',
                borderRadius: '10px',
                background: 'var(--ivory)',
                border: '1px solid var(--border)',
                fontSize: '12px',
              },
            },
              el('strong', {}, `What's New in v${ver.versionName}: `),
              ver.releaseNotes
            )
          : null
      )
    ),
    el('div', { className: 'card' },
      el('div', { className: 'card-header' },
        el('h3', { className: 'card-title' }, 'ABOUT THIS APPLICATION'),
        el('span', { className: 'muted', style: { fontSize: '12px' } }, 'Practice & Platform Information')
      ),
      el('div', { className: 'card-body' },
        infoRow('Practice Name', appState.firmProfile?.firmName || 'B Square and Associates'),
        infoRow('Practice Focus', appState.firmProfile?.subtitle || 'Tax & Management Services'),
        infoRow('Authorized Signatory', appState.firmProfile?.partnerName || cfg?.defaultSignatory || 'Balamuruga B'),
        infoRow('Official Support Email', cfg?.supportEmail || 'bsquareandassociates@gmail.com'),
        infoRow('Installed Version', `v${ver.versionName} (Build ${ver.versionCode})`),
        infoRow('Cloud Sync Project', cfg?.firebase?.projectId || 'Connected'),
        infoRow('Signed-In Account', `${appState.user?.email || ''} (${ctx.perms.role})`),
        infoRow('Core Modules', 'GST/Non-GST Invoicing, Partial Payments & TDS 194J, Client Ledgers, Expenses, Recurring Retainers, A4 PDF Print & Excel CSV'),
        el('div', { className: 'muted', style: { fontSize: '11px', marginTop: '12px' } },
          'All billing records synchronize in real time with the B Square Android app over Firebase Firestore.'
        )
      )
    )
  );
}

function switchTab(nextTab) {
  appState.tab = nextTab;
  renderApp();
}

function selectWorkspace(ws) {
  if (appState.unsubscribe) {
    appState.unsubscribe();
    appState.unsubscribe = null;
  }
  appState.activeWorkspace = ws;
  appState.firmProfile = null;
  appState.clients = [];
  appState.invoices = [];
  appState.payments = [];
  appState.expenses = [];
  appState.retainers = [];
  appState.teamMembers = [];

  appState.unsubscribe = subscribeWorkspace(ws.ownerUid, {
    onFirmProfile: (profile) => {
      appState.firmProfile = profile;
      appState.lastSyncAt = new Date();
      renderApp();
    },
    onCollection: (key, items) => {
      appState[key] = items;
      appState.lastSyncAt = new Date();
      renderApp();
      if (key === 'invoices' || key === 'clients') {
        setTimeout(() => runAutoDailyEmailCheck(getContext(), renderApp), 1200);
      }
    },
    onError: (err) => {
      showToast(`Sync notice: ${err.message || 'Check permissions'}`);
    },
  });
  renderApp();
}

function renderApp() {
  const root = document.getElementById('app-root');
  if (!root) return;
  clearNode(root);

  if (appState.bootError) {
    root.appendChild(
      el('div', { className: 'boot-screen' },
        el('div', { className: 'boot-card' },
          el('div', { className: 'brand-badge-lg' }, 'B'),
          el('h2', { className: 'serif' }, 'Setup Notice'),
          el('p', { className: 'muted', style: { fontSize: '13px', lineHeight: '1.6' } }, appState.bootError)
        )
      )
    );
    return;
  }

  if (!appState.ready) {
    root.appendChild(
      el('div', { className: 'boot-screen' },
        el('div', { className: 'boot-card' },
          el('div', { className: 'brand-badge-lg' }, 'B'),
          el('h2', { className: 'serif' }, 'B Square and Associates'),
          el('p', { className: 'muted' }, 'Connecting to Windows Companion Server...')
        )
      )
    );
    return;
  }

  if (!appState.user) {
    root.appendChild(renderSignInScreen());
    return;
  }

  const ctx = getContext();
  const dueRet = getDueRetainers().length;
  const dueRem = getDueReminders().length;
  const pendingExp = appState.expenses.filter((e) => e.status === 'PENDING').length;
  const totalUsersCount = 1 + appState.teamMembers.length;

  const navItems = [
    { id: 'overview', label: 'Overview' },
    { id: 'invoices', label: 'Invoices', badge: appState.invoices.length },
    { id: 'reminders', label: 'Reminders', badge: dueRem || null },
    { id: 'clients', label: 'Clients & Ledgers', badge: appState.clients.length },
    { id: 'expenses', label: 'Expenses', badge: pendingExp || null },
    { id: 'retainers', label: 'Retainers', badge: dueRet || null },
    { id: 'team', label: 'Team & Users', badge: totalUsersCount },
    { id: 'firm', label: 'Firm & Backup' },
    { id: 'about', label: 'About & Updates', badge: appState.updateCheck?.updateAvailable ? 'NEW' : null },
  ];

  const titles = {
    overview: ['Executive Overview', 'Live two-way cloud sync with your B Square Android app'],
    invoices: ['Invoices & Payments', 'Create bills, record partial payments & TDS, print A4 PDFs'],
    reminders: ['WhatsApp & Email Payment Reminders', 'Smart overdue queue, one-click WhatsApp Web & automatic local SMTP emails'],
    clients: ['Clients & Account Ledgers', 'Manage client records and print running Dr/Cr statements'],
    expenses: ['Expenses & Approvals', 'Log practice disbursements and process Admin approvals'],
    retainers: ['Recurring Retainers', 'One-click monthly, quarterly, and annual retainer billing'],
    team: ['Team, Roles & Powers', `${totalUsersCount} workspace user(s) • View roles, capabilities, and manage team access`],
    firm: ['Firm Profile & Laptop Backup', 'Sync practice letterhead settings and save local PC backups'],
    about: ['About & Software Updates', 'App version, release notes, and one-click synchronized updates'],
  };

  let bodyView;
  if (appState.tab === 'invoices') bodyView = renderInvoicesTab(ctx);
  else if (appState.tab === 'reminders') bodyView = renderRemindersTab(ctx, { renderApp, openInvoiceDetailModal });
  else if (appState.tab === 'clients') bodyView = renderClientsTab(ctx);
  else if (appState.tab === 'expenses') bodyView = renderExpensesTab(ctx);
  else if (appState.tab === 'retainers') bodyView = renderRetainersTab(ctx);
  else if (appState.tab === 'team') bodyView = renderTeamTab(ctx);
  else if (appState.tab === 'firm') bodyView = renderFirmTab(ctx);
  else if (appState.tab === 'about') bodyView = renderAboutTab(ctx);
  else bodyView = renderOverviewTab(ctx);

  const wsSelector = appState.workspaces.length > 1
    ? el('select', {
        className: 'select-input',
        style: { width: '100%', marginBottom: '10px', height: '34px', fontSize: '12px' },
        onChange: (ev) => {
          const picked = appState.workspaces.find((w) => w.ownerUid === ev.target.value);
          if (picked) selectWorkspace(picked);
        },
      }, ...appState.workspaces.map((w) =>
        el('option', { value: w.ownerUid, selected: w.ownerUid === appState.activeWorkspace?.ownerUid }, `${w.firmName} (${w.role})`)
      ))
    : null;

  root.appendChild(
    el('div', { className: 'shell' },
      el('aside', { className: 'sidebar' },
        el('div', { className: 'sidebar-brand' },
          el('div', { className: 'brand-badge' }, 'B'),
          el('div', {},
            el('div', { className: 'sidebar-brand-title' }, 'B Square'),
            el('div', { className: 'sidebar-brand-sub' }, 'Windows Desk')
          )
        ),
        el('nav', { className: 'nav-list' },
          ...navItems.map((n) =>
            el('button', {
              className: `nav-item${appState.tab === n.id ? ' active' : ''}`,
              onClick: () => switchTab(n.id),
            },
              el('span', {}, n.label),
              n.badge ? el('span', { className: 'nav-badge' }, String(n.badge)) : null
            )
          )
        ),
        el('div', { className: 'sidebar-footer' },
          el('div', { className: 'sync-pill' },
            el('span', { className: 'sync-dot' }),
            appState.lastSyncAt ? `Live Sync • ${appState.lastSyncAt.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}` : 'Syncing Cloud...'
          ),
          wsSelector,
          el('div', { style: { fontWeight: '600', color: '#fff', overflow: 'hidden', textOverflow: 'ellipsis' } }, appState.user.displayName || 'Practice User'),
          el('div', { style: { fontSize: '11px', opacity: '0.8', overflow: 'hidden', textOverflow: 'ellipsis' } }, appState.user.email || ''),
          el('div', { style: { fontSize: '11px', color: '#e8cfa0', marginTop: '4px', fontWeight: '600' } },
            `Role: ${ctx.perms.label} • ${totalUsersCount} User(s)`
          ),
          el('div', { style: { fontSize: '10px', opacity: '0.82', marginTop: '2px', lineHeight: '1.35' } },
            ctx.perms.summary
          ),
          el('div', { className: 'mono', style: { fontSize: '10px', opacity: '0.7', marginTop: '4px' } },
            `v${appState.appVersion?.versionName || '1.2.11'} (Build ${appState.appVersion?.versionCode || 15})`
          ),
          el('button', {
            className: 'btn btn-sm',
            style: {
              width: '100%',
              marginTop: '8px',
              background: appState.updateCheck?.updateAvailable ? 'var(--gold)' : 'rgba(232,207,160,0.16)',
              color: appState.updateCheck?.updateAvailable ? '#fff' : '#f6ecd4',
              borderColor: 'rgba(232,207,160,0.35)',
            },
            disabled: appState.checkingUpdate || appState.installingUpdate,
            onClick: () => {
              if (appState.updateCheck?.updateAvailable) {
                installAvailableUpdateNow();
              } else {
                switchTab('about');
                checkForAppUpdates(false);
              }
            },
          }, appState.installingUpdate
            ? 'Updating...'
            : appState.checkingUpdate
              ? 'Checking...'
              : appState.updateCheck?.updateAvailable
                ? `Update to v${appState.updateCheck.latestVersionName}`
                : 'Update App'),
          el('button', {
            className: 'btn btn-sm',
            style: { width: '100%', marginTop: '6px', background: 'rgba(255,255,255,0.1)', color: '#fff', borderColor: 'rgba(255,255,255,0.2)' },
            onClick: () => signOutGoogle(),
          }, 'Sign Out')
        )
      ),
      el('main', { className: 'main-area' },
        el('header', { className: 'topbar' },
          el('div', {},
            el('h1', { className: 'topbar-title' }, titles[appState.tab][0]),
            el('div', { className: 'topbar-sub' }, titles[appState.tab][1])
          ),
          el('div', { className: 'topbar-actions' },
            ctx.perms.canManageBilling
              ? el('button', { className: 'btn btn-gold btn-sm', onClick: () => openInvoiceEditorModal(ctx) }, '+ New Invoice')
              : null,
            ctx.perms.canManageBilling
              ? el('button', { className: 'btn btn-sm', onClick: () => openClientModal(ctx) }, '+ Client')
              : null,
            ctx.perms.canManageTeam
              ? el('button', { className: 'btn btn-sm', onClick: () => openTeamMemberModal(ctx) }, '+ User')
              : null,
            el('button', {
              className: 'btn btn-sm',
              onClick: async () => {
                try { await saveLocalLaptopBackup(); } catch (err) { showToast(err.message || 'Backup failed.'); }
              },
            }, 'Laptop Backup'),
            el('button', {
              className: appState.updateCheck?.updateAvailable ? 'btn btn-gold btn-sm' : 'btn btn-sm',
              disabled: appState.checkingUpdate || appState.installingUpdate,
              onClick: () => {
                if (appState.updateCheck?.updateAvailable) {
                  installAvailableUpdateNow();
                } else {
                  switchTab('about');
                  checkForAppUpdates(false);
                }
              },
            }, appState.installingUpdate
              ? 'Updating...'
              : appState.checkingUpdate
                ? 'Checking...'
                : appState.updateCheck?.updateAvailable
                  ? `Update v${appState.updateCheck.latestVersionName}`
                  : 'Update App')
          )
        ),
        el('div', { className: 'content' }, bodyView)
      )
    )
  );
}

async function boot() {
  try {
    const cfg = await initFirebaseFromServer();
    if (cfg?.appVersion) appState.appVersion = cfg.appVersion;
    if (cfg?.updateConfig) appState.updateConfig = cfg.updateConfig;
    try {
      await completeRedirectSignIn();
    } catch (err) {
      appState.authError = {
        code: err?.code || '',
        message: err?.message || 'Unable to complete Google Sign-In redirect.',
      };
    }
    appState.ready = true;
    checkForAppUpdates(true);
    fetchSmtpStatus().then((data) => {
      if (data) {
        appState.smtpConfig = data.smtp;
        appState.reminderLogs = data.logs || [];
        renderApp();
      }
    }).catch(() => {});
    watchAuthState(async (user) => {
      if (appState.unsubscribe) {
        appState.unsubscribe();
        appState.unsubscribe = null;
      }
      appState.user = user;
      if (!user) {
        appState.workspaces = [];
        appState.activeWorkspace = null;
        renderApp();
        return;
      }
      appState.authError = null;
      const workspaces = await loadAvailableWorkspaces(user);
      appState.workspaces = workspaces;
      selectWorkspace(workspaces[0]);
    });
  } catch (err) {
    appState.bootError = err.message || 'Could not initialize Windows Companion Server.';
    renderApp();
  }
}

boot();
