// Safe DOM builder & Indian CA billing utilities for B Square Windows Companion

export const ENTITY_TYPES = [
  { value: 'PRIVATE_LIMITED', label: 'Private Limited' },
  { value: 'LLP', label: 'LLP' },
  { value: 'PARTNERSHIP', label: 'Partnership Firm' },
  { value: 'PROPRIETORSHIP', label: 'Proprietorship' },
  { value: 'INDIVIDUAL', label: 'Individual / HUF' },
  { value: 'TRUST', label: 'Trust / Society' },
  { value: 'OTHER', label: 'Other' },
];

export const PAYMENT_MODES = [
  { value: 'NEFT_RTGS', label: 'NEFT / RTGS' },
  { value: 'UPI', label: 'UPI' },
  { value: 'IMPS', label: 'IMPS' },
  { value: 'CHEQUE', label: 'Cheque' },
  { value: 'BANK_TRANSFER', label: 'Bank Transfer' },
  { value: 'CASH', label: 'Cash' },
];

export const EXPENSE_CATEGORIES = [
  { value: 'OFFICE_OVERHEAD', label: 'Office Overhead' },
  { value: 'CLIENT_DISBURSEMENT', label: 'Client Disbursement' },
  { value: 'STATUTORY_FEE', label: 'Statutory / Govt Fee' },
  { value: 'TRAVEL', label: 'Travel & Conveyance' },
  { value: 'SOFTWARE_TOOLS', label: 'Software & Subscriptions' },
  { value: 'STAFF_WELFARE', label: 'Staff & Admin' },
  { value: 'UTILITIES', label: 'Utilities & Rent' },
  { value: 'OTHER', label: 'Other Expense' },
];

export const RETAINER_FREQUENCIES = [
  { value: 'MONTHLY', label: 'Monthly', months: 1 },
  { value: 'QUARTERLY', label: 'Quarterly', months: 3 },
  { value: 'HALF_YEARLY', label: 'Half-Yearly', months: 6 },
  { value: 'YEARLY', label: 'Yearly', months: 12 },
];

export const INDIAN_STATES = [
  { code: '27', name: 'Maharashtra' },
  { code: '29', name: 'Karnataka' },
  { code: '33', name: 'Tamil Nadu' },
  { code: '07', name: 'Delhi' },
  { code: '24', name: 'Gujarat' },
  { code: '36', name: 'Telangana' },
  { code: '19', name: 'West Bengal' },
  { code: '09', name: 'Uttar Pradesh' },
  { code: '08', name: 'Rajasthan' },
  { code: '06', name: 'Haryana' },
  { code: '32', name: 'Kerala' },
  { code: '37', name: 'Andhra Pradesh' },
  { code: '23', name: 'Madhya Pradesh' },
  { code: '03', name: 'Punjab' },
  { code: '21', name: 'Odisha' },
  { code: '10', name: 'Bihar' },
  { code: '30', name: 'Goa' },
];

export const CA_SERVICE_PRESETS = [
  { title: 'Income Tax Return (ITR) Preparation & Filing', sacCode: '998231', rateRupees: 5000, gstPercent: 18 },
  { title: 'Monthly GST Return Filing (GSTR-1 / 3B)', sacCode: '998232', rateRupees: 4500, gstPercent: 18 },
  { title: 'GST Annual Reconciliation (GSTR-9)', sacCode: '998232', rateRupees: 12000, gstPercent: 18 },
  { title: 'TDS / TCS Quarterly Return Filing', sacCode: '998232', rateRupees: 3500, gstPercent: 18 },
  { title: 'Accounting & Bookkeeping Retainer', sacCode: '998222', rateRupees: 12000, gstPercent: 18 },
  { title: 'Payroll & PF / ESI Compliance', sacCode: '998222', rateRupees: 6000, gstPercent: 18 },
  { title: 'ROC / MCA Compliance Assistance', sacCode: '998222', rateRupees: 8000, gstPercent: 18 },
  { title: 'Management Consulting & Business Advisory', sacCode: '998311', rateRupees: 15000, gstPercent: 18 },
];

export const REIMBURSEMENT_PRESETS = [
  { title: 'Income Tax Challan Paid', category: 'Income Tax Challan', refHint: 'CIN / BSR / Challan No.' },
  { title: 'GST Challan Paid', category: 'GST Challan', refHint: 'CPIN / CIN' },
  { title: 'ROC / MCA Filing Fee', category: 'ROC / MCA Fee', refHint: 'SRN' },
  { title: 'Late Fee / Penalty Paid', category: 'Late Fee / Penalty', refHint: 'Challan / Ref No.' },
  { title: 'Stamp Duty / Govt. Fee', category: 'Stamp Duty / Govt Fee', refHint: 'Receipt / GRN No.' },
  { title: 'Other Third-Party Reimbursement', category: 'Other Reimbursement', refHint: 'Voucher / Ref No.' },
];

export const USER_ROLES = [
  {
    value: 'ADMIN',
    label: 'Admin',
    summary: 'Full control: approve expenses, manage users, billing & firm settings',
    powers: [
      'Manage Team Users & Roles',
      'Firm Settings & Backups',
      'Approve / Reject Expenses',
      'Record Payments & TDS',
      'Create / Edit Clients, Invoices & Retainers',
      'Submit Expenses & Full Ledger Exports',
    ],
    capabilities: {
      manageTeam: true,
      firmSettings: true,
      approveExpenses: true,
      recordPayments: true,
      manageBilling: true,
      submitExpenses: true,
    },
  },
  {
    value: 'ACCOUNTANT',
    label: 'Accountant',
    summary: 'Create/edit invoices, record payments & TDS, submit expenses',
    powers: [
      'Record Payments & TDS 194J',
      'Create / Edit Clients, Invoices & Retainers',
      'Submit Expenses',
      'View All Ledgers & Exports',
    ],
    capabilities: {
      manageTeam: false,
      firmSettings: false,
      approveExpenses: false,
      recordPayments: true,
      manageBilling: true,
      submitExpenses: true,
    },
  },
  {
    value: 'MANAGER',
    label: 'Manager',
    summary: 'Manage clients, issue invoices & reminders, submit expenses',
    powers: [
      'Create / Edit Clients, Invoices & Retainers',
      'Send Payment Reminders',
      'Submit Expenses',
      'View Ledgers & Reports',
    ],
    capabilities: {
      manageTeam: false,
      firmSettings: false,
      approveExpenses: false,
      recordPayments: false,
      manageBilling: true,
      submitExpenses: true,
    },
  },
  {
    value: 'STAFF',
    label: 'Staff',
    summary: 'Submit & track own expenses, view clients and invoices',
    powers: [
      'Submit & Track Own Expenses',
      'View Clients, Invoices & Retainers (Read-Only)',
    ],
    capabilities: {
      manageTeam: false,
      firmSettings: false,
      approveExpenses: false,
      recordPayments: false,
      manageBilling: false,
      submitExpenses: true,
    },
  },
  {
    value: 'VIEWER',
    label: 'Viewer',
    summary: 'Read-only access to invoices, expenses & reports',
    powers: [
      'View Invoices, Clients, Expenses & Team Directory (Read-Only)',
    ],
    capabilities: {
      manageTeam: false,
      firmSettings: false,
      approveExpenses: false,
      recordPayments: false,
      manageBilling: false,
      submitExpenses: false,
    },
  },
];

export function getUserRoleMeta(role) {
  const key = String(role || 'VIEWER').trim().toUpperCase();
  return USER_ROLES.find((r) => r.value === key) || USER_ROLES[USER_ROLES.length - 1];
}

export function normalizeEmail(raw) {
  return String(raw || '').trim().toLowerCase().slice(0, 120);
}

export function normalizePhoneE164(raw, defaultCountryCode = '+91') {
  const stripped = String(raw || '').trim().replace(/[\s\-()]/g, '');
  if (!stripped) return '';
  const digitsOnly = stripped.replace(/^\+/, '').replace(/\D/g, '');
  if (digitsOnly.length < 7) return '';
  if (stripped.startsWith('+')) return `+${digitsOnly}`.slice(0, 30);
  if (digitsOnly.length === 10) return `${defaultCountryCode}${digitsOnly}`.slice(0, 30);
  if (digitsOnly.length === 11 && digitsOnly.startsWith('0')) return `${defaultCountryCode}${digitsOnly.slice(1)}`.slice(0, 30);
  return `+${digitsOnly}`.slice(0, 30);
}

export function isValidMemberKey(key) {
  return /^[a-zA-Z0-9._%+\-@]{3,120}$/.test(String(key || ''));
}

export function buildInviteDocId(workspaceOwnerId, memberKey) {
  const safeKey = String(memberKey || '').replace(/[^a-zA-Z0-9_\-]/g, '_');
  return `${workspaceOwnerId}_${safeKey}`.slice(0, 120);
}


/**
 * Safe DOM element builder — always uses textContent (never innerHTML).
 */
export function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  if (attrs) {
    for (const [key, val] of Object.entries(attrs)) {
      if (val === null || val === undefined || val === false) continue;
      if (key === 'className') {
        node.className = String(val);
      } else if (key === 'style' && typeof val === 'object') {
        Object.assign(node.style, val);
      } else if (key.startsWith('on') && typeof val === 'function') {
        node.addEventListener(key.slice(2).toLowerCase(), val);
      } else if (key === 'value') {
        node.value = String(val);
      } else if (key === 'checked') {
        node.checked = Boolean(val);
      } else if (key === 'disabled') {
        node.disabled = Boolean(val);
      } else {
        node.setAttribute(key, val === true ? '' : String(val));
      }
    }
  }
  const flat = children.flat(Infinity);
  for (const child of flat) {
    if (child === null || child === undefined || child === false) continue;
    if (child instanceof Node) {
      node.appendChild(child);
    } else {
      node.appendChild(document.createTextNode(String(child)));
    }
  }
  return node;
}

export function clearNode(node) {
  while (node.firstChild) {
    node.removeChild(node.firstChild);
  }
}

export function todayIso() {
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function addDaysIso(baseIso, days) {
  const safe = /^\d{4}-\d{2}-\d{2}$/.test(baseIso || '') ? baseIso : todayIso();
  const [y, m, d] = safe.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + Number(days || 0)));
  return dt.toISOString().slice(0, 10);
}

export function addMonthsIso(baseIso, months) {
  const safe = /^\d{4}-\d{2}-\d{2}$/.test(baseIso || '') ? baseIso : todayIso();
  const [y, m, d] = safe.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1 + Number(months || 1), d));
  return dt.toISOString().slice(0, 10);
}

export function formatDisplayDate(iso) {
  if (!iso || iso.length !== 10) return iso || '—';
  const [y, m, d] = iso.split('-').map(Number);
  const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  if (!y || !m || !d || m < 1 || m > 12) return iso;
  return `${String(d).padStart(2, '0')} ${months[m - 1]} ${y}`;
}

export function currentFinancialYear() {
  const d = new Date();
  const startYear = d.getMonth() >= 3 ? d.getFullYear() : d.getFullYear() - 1;
  const endShort = String((startYear + 1) % 100).padStart(2, '0');
  return `FY ${startYear}-${endShort}`;
}

export function financialYearOptions() {
  const d = new Date();
  const cur = d.getMonth() >= 3 ? d.getFullYear() : d.getFullYear() - 1;
  const out = [];
  for (let y = cur + 2; y >= cur - 4; y--) {
    out.push(`FY ${y}-${String((y + 1) % 100).padStart(2, '0')}`);
  }
  return out;
}

export function formatInr(paise, showDecimals = true) {
  const n = Number(paise || 0);
  const neg = n < 0;
  const rupees = Math.abs(n) / 100;
  const fmt = new Intl.NumberFormat('en-IN', {
    minimumFractionDigits: showDecimals ? 2 : 0,
    maximumFractionDigits: showDecimals ? 2 : 0,
  }).format(rupees);
  return `${neg ? '-' : ''}₹${fmt}`;
}

export function parseRupeesToPaise(raw) {
  const cleaned = String(raw || '').replace(/[₹,\s]/g, '');
  const val = Number(cleaned);
  if (!Number.isFinite(val) || val <= 0) return 0;
  return Math.round(val * 100);
}

export function paiseToEditable(paise) {
  const n = Number(paise || 0);
  if (n <= 0) return '';
  return n % 100 === 0 ? String(n / 100) : (n / 100).toFixed(2);
}

const ONES = [
  '', 'One', 'Two', 'Three', 'Four', 'Five', 'Six', 'Seven', 'Eight', 'Nine',
  'Ten', 'Eleven', 'Twelve', 'Thirteen', 'Fourteen', 'Fifteen', 'Sixteen',
  'Seventeen', 'Eighteen', 'Nineteen',
];
const TENS = ['', '', 'Twenty', 'Thirty', 'Forty', 'Fifty', 'Sixty', 'Seventy', 'Eighty', 'Ninety'];

function twoDigits(n) {
  return n < 20 ? ONES[n] : `${TENS[Math.floor(n / 10)]} ${ONES[n % 10]}`.trim();
}
function threeDigits(n) {
  const h = Math.floor(n / 100);
  const r = n % 100;
  return `${h ? `${ONES[h]} Hundred` : ''}${h && r ? ' ' : ''}${r ? twoDigits(r) : ''}`;
}
function numberToIndianWords(num) {
  if (num === 0) return 'Zero';
  let n = Math.floor(num);
  const parts = [];
  const cr = Math.floor(n / 10000000);
  n %= 10000000;
  if (cr) parts.push(`${numberToIndianWords(cr)} Crore`);
  const lakh = Math.floor(n / 100000);
  n %= 100000;
  if (lakh) parts.push(`${twoDigits(lakh)} Lakh`);
  const th = Math.floor(n / 1000);
  n %= 1000;
  if (th) parts.push(`${twoDigits(th)} Thousand`);
  if (n) parts.push(threeDigits(n));
  return parts.join(' ');
}

export function amountInWordsIndian(paise) {
  const safe = Math.max(0, Math.round(Number(paise || 0)));
  const rupees = Math.floor(safe / 100);
  const rem = safe % 100;
  if (rupees === 0 && rem === 0) return 'Rupees Zero Only';
  let out = `Rupees ${numberToIndianWords(rupees)}`;
  if (rem > 0) out += ` and ${numberToIndianWords(rem)} Paise`;
  return `${out} Only`.replace(/\s+/g, ' ').trim();
}

export function invoiceBalancePaise(inv) {
  const settled = Number(inv.amountPaidPaise || 0) + Number(inv.tdsDeductedPaise || 0);
  return Math.max(0, Number(inv.grandTotalPaise || 0) - settled);
}

export function invoiceReimbursementPaise(inv) {
  if (!inv) return 0;
  const direct = Number(inv.reimbursementPaise || 0);
  if (direct > 0) return direct;
  if (Array.isArray(inv.reimbursements)) {
    return inv.reimbursements.reduce((s, r) => s + Math.max(0, Math.round(Number(r?.amountPaise || 0))), 0);
  }
  return 0;
}

export function invoiceFeeRevenuePaise(inv) {
  if (!inv) return 0;
  return Math.max(0, Number(inv.subtotalPaise || 0) + Number(inv.totalTaxPaise || 0));
}

export function isInvoiceOverdue(inv) {
  if (!inv) return false;
  if (inv.status !== 'ISSUED' && inv.status !== 'PARTIALLY_PAID') return false;
  if (invoiceBalancePaise(inv) <= 0) return false;
  return Boolean(inv.dueDate && inv.dueDate < todayIso());
}

export function resolvedHeaderEmail(firm) {
  const raw = (firm?.email || '').trim();
  if (!raw || raw.toLowerCase() === 'balathegreat5599@gmail.com') {
    return 'bsquareandassociates@gmail.com';
  }
  return raw;
}

export function resolvedSignatory(firm) {
  return (firm?.partnerName || '').trim() || 'Balamuruga B';
}

export function isValidUpiId(upiId) {
  const trimmed = String(upiId || '').trim();
  return Boolean(trimmed && /^[a-zA-Z0-9._\-]{2,256}@[a-zA-Z0-9]{2,64}$/.test(trimmed));
}

export function buildUpiPaymentUri({ upiId, payeeName, amountPaise = 0, transactionRef = '', transactionNote = '' }) {
  const cleanPa = String(upiId || '').trim();
  if (!isValidUpiId(cleanPa)) return '';
  const cleanPn = (String(payeeName || '').trim() || 'B Square and Associates').slice(0, 60);
  const params = [
    `pa=${encodeURIComponent(cleanPa)}`,
    `pn=${encodeURIComponent(cleanPn)}`,
    'cu=INR',
  ];
  const amt = Number(amountPaise || 0);
  if (amt > 0) {
    params.push(`am=${(amt / 100).toFixed(2)}`);
  }
  const cleanRef = String(transactionRef || '').trim().replace(/[^a-zA-Z0-9._\-/]/g, '').slice(0, 35);
  if (cleanRef) {
    params.push(`tr=${encodeURIComponent(cleanRef)}`);
  }
  const cleanNote = String(transactionNote || '').trim().slice(0, 80);
  if (cleanNote) {
    params.push(`tn=${encodeURIComponent(cleanNote)}`);
  }
  return `upi://pay?${params.join('&')}`;
}

export function normalizeWhatsAppDigits(rawPhone) {
  const cleaned = String(rawPhone || '').trim();
  if (!cleaned) return '';
  const digits = cleaned.replace(/\D/g, '');
  if (digits.length < 7) return '';
  if (cleaned.startsWith('+')) return digits;
  if (digits.length === 10) return `91${digits}`;
  if (digits.length === 11 && digits.startsWith('0')) return `91${digits.slice(1)}`;
  return digits;
}

export function openWhatsAppWeb(phone, message) {
  const digits = normalizeWhatsAppDigits(phone);
  const encoded = encodeURIComponent(message);
  const url = digits ? `https://wa.me/${digits}?text=${encoded}` : `https://wa.me/?text=${encoded}`;
  window.open(url, '_blank', 'noopener,noreferrer');
}

export const REMINDER_TONES = [
  { value: 'AUTO', label: 'Auto (Smart)' },
  { value: 'POLITE', label: 'Polite / Gentle' },
  { value: 'FIRM', label: 'Firm / Overdue' },
  { value: 'FINAL', label: 'Final Notice' },
];

export const SMTP_PRESETS = [
  { value: 'gmail', label: 'Gmail (App Password)', host: 'smtp.gmail.com', port: 465, secure: true },
  { value: 'zoho', label: 'Zoho Mail India', host: 'smtp.zoho.in', port: 465, secure: true },
  { value: 'outlook', label: 'Outlook / Microsoft 365', host: 'smtp.office365.com', port: 587, secure: false },
  { value: 'custom', label: 'Custom SMTP Server', host: '', port: 465, secure: true },
];

export function daysPastDueInvoice(invoice, today = todayIso()) {
  const due = String(invoice?.dueDate || '').slice(0, 10);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(due) || !/^\d{4}-\d{2}-\d{2}$/.test(today)) return 0;
  const [ty, tm, td] = today.split('-').map(Number);
  const [dy, dm, dd] = due.split('-').map(Number);
  return Math.round((Date.UTC(ty, tm - 1, td) - Date.UTC(dy, dm - 1, dd)) / 86400000);
}

export function nextReminderDateForInvoice(invoice) {
  if (!invoice) return '';
  if (invoice.status !== 'ISSUED' && invoice.status !== 'PARTIALLY_PAID') return '';
  if (invoiceBalancePaise(invoice) <= 0 || invoice.reminderEnabled === false) return '';
  const interval = Math.max(1, Math.min(30, Number(invoice.reminderIntervalDays || 7)));
  if (invoice.lastReminderSentDate && invoice.lastReminderSentDate.length === 10) {
    return addDaysIso(invoice.lastReminderSentDate, interval);
  }
  const anchor = invoice.initialEmailSentDate?.length === 10
    ? invoice.initialEmailSentDate
    : invoice.issueDate;
  return addDaysIso(anchor, interval);
}

export function getInvoiceReminderBucket(invoice, today = todayIso()) {
  if (!invoice) return 'NONE';
  if (invoice.status !== 'ISSUED' && invoice.status !== 'PARTIALLY_PAID') return 'NONE';
  if (invoiceBalancePaise(invoice) <= 0) return 'NONE';
  if (invoice.reminderEnabled === false) return 'PAUSED';
  const daysPast = daysPastDueInvoice(invoice, today);
  if (daysPast > 0) return 'OVERDUE';
  if (daysPast === 0) return 'DUE_TODAY';
  if (daysPast >= -7) return 'UPCOMING';
  return 'LATER';
}

export function isInvoiceReminderDueToday(invoice, today = todayIso()) {
  if (!invoice) return false;
  if (invoice.status !== 'ISSUED' && invoice.status !== 'PARTIALLY_PAID') return false;
  if (invoiceBalancePaise(invoice) <= 0 || invoice.reminderEnabled === false) return false;
  if (invoice.lastReminderSentDate === today) return false;
  const due = String(invoice.dueDate || '').slice(0, 10);
  if (due && due <= today) {
    const nextDue = nextReminderDateForInvoice(invoice);
    if (!invoice.lastReminderSentDate) return true;
    return !nextDue || nextDue <= today;
  }
  return false;
}

export function resolveReminderTone(invoice, requestedTone = 'AUTO', today = todayIso()) {
  if (requestedTone && requestedTone !== 'AUTO') return requestedTone;
  const daysPast = daysPastDueInvoice(invoice, today);
  const count = Number(invoice?.reminderCount || 0);
  if (daysPast >= 15 || count >= 3) return 'FINAL';
  if (daysPast > 0) return 'FIRM';
  return 'POLITE';
}

export function buildInvoiceMessage(firm, invoice, client, isReminder, requestedTone = 'AUTO') {
  const firmName = firm?.firmName || 'B Square and Associates';
  const greeting = client?.contactPerson?.trim() || invoice.clientName;
  const bal = invoiceBalancePaise(invoice);
  const reimbTotal = invoiceReimbursementPaise(invoice);
  const daysPast = daysPastDueInvoice(invoice);
  const tone = resolveReminderTone(invoice, requestedTone);
  const nextNo = Number(invoice.reminderCount || 0) + 1;

  let intro = `Greetings from *${firmName}*! Please find details of Invoice *${invoice.invoiceNumber}* dated ${formatDisplayDate(invoice.issueDate)}.`;
  if (isReminder) {
    if (tone === 'FINAL') {
      intro = `Final payment reminder (#${nextNo}) from *${firmName}* — Invoice *${invoice.invoiceNumber}* (${formatDisplayDate(invoice.issueDate)}) is *${Math.max(daysPast, 0)} day(s) overdue*. Kindly clear this balance urgently.`;
    } else if (tone === 'FIRM') {
      intro = `Follow-up payment reminder (#${nextNo}) from *${firmName}* — Invoice *${invoice.invoiceNumber}* was due on ${formatDisplayDate(invoice.dueDate)} (*${Math.max(daysPast, 1)} day(s) overdue*).`;
    } else if (daysPast === 0) {
      intro = `Kind payment reminder (#${nextNo}) from *${firmName}* — Invoice *${invoice.invoiceNumber}* is *due today (${formatDisplayDate(invoice.dueDate)})*.`;
    } else {
      intro = `Friendly payment reminder (#${nextNo}) from *${firmName}* for Invoice *${invoice.invoiceNumber}* due on ${formatDisplayDate(invoice.dueDate)}.`;
    }
  }

  const lines = [
    `Dear ${greeting},`,
    '',
    intro,
    '',
    `*Invoice No.:* ${invoice.invoiceNumber}`,
    `*Financial Year:* ${invoice.financialYear || currentFinancialYear()}`,
    ...(reimbTotal > 0 ? [`*Reimbursements (Non-GST):* ${formatInr(reimbTotal)}`] : []),
    `*Invoice Total:* ${formatInr(invoice.grandTotalPaise)}`,
    ...(Number(invoice.amountPaidPaise || 0) + Number(invoice.tdsDeductedPaise || 0) > 0
      ? [`*Received / TDS Adjusted:* ${formatInr(Number(invoice.amountPaidPaise || 0) + Number(invoice.tdsDeductedPaise || 0))}`]
      : []),
    ...(bal > 0 ? [`*Balance Payable:* ${formatInr(bal)}`, `*Due Date:* ${formatDisplayDate(invoice.dueDate)}`] : ['*Status:* Paid in Full']),
    ...(firm?.upiId && bal > 0 ? ['', `*UPI ID:* ${firm.upiId}`] : []),
    ...(firm?.bankName && bal > 0 ? [`*Bank:* ${firm.bankName} | A/c: ${firm.accountNo || ''} | IFSC: ${firm.ifscCode || ''}`] : []),
    ...(isReminder && bal > 0 ? ['', 'Please share the UTR / payment screenshot once remitted so we can update our records and stop further reminders.'] : []),
    '',
    'Regards,',
    resolvedSignatory(firm),
    firmName,
    `Email: ${resolvedHeaderEmail(firm)}`,
  ];
  return lines.join('\n');
}

export function buildReminderEmailPayload(firm, invoice, client, requestedTone = 'AUTO') {
  const firmName = firm?.firmName || 'B Square and Associates';
  const signatory = resolvedSignatory(firm);
  const supportEmail = resolvedHeaderEmail(firm);
  const to = String(client?.email || invoice?.clientEmail || '').trim();
  const greeting = client?.contactPerson?.trim() || invoice.clientName;
  const bal = invoiceBalancePaise(invoice);
  const reimbTotal = invoiceReimbursementPaise(invoice);
  const feeTotal = invoiceFeeRevenuePaise(invoice);
  const settled = Number(invoice.amountPaidPaise || 0) + Number(invoice.tdsDeductedPaise || 0);
  const daysPast = daysPastDueInvoice(invoice);
  const tone = resolveReminderTone(invoice, requestedTone);
  const nextNo = Number(invoice.reminderCount || 0) + 1;

  let subject;
  let opening;
  if (tone === 'FINAL') {
    subject = `Final Payment Notice #${nextNo}: Invoice ${invoice.invoiceNumber} — ${formatInr(bal)} (${Math.max(daysPast, 0)} days overdue)`;
    opening = `This is our final follow-up reminder (#${nextNo}) regarding Invoice ${invoice.invoiceNumber} dated ${formatDisplayDate(invoice.issueDate)}, which remains unpaid ${Math.max(daysPast, 0)} day(s) past its due date of ${formatDisplayDate(invoice.dueDate)}. Kindly treat this matter as urgent and arrange settlement today.`;
  } else if (tone === 'FIRM') {
    subject = `Payment Reminder #${nextNo} (Overdue ${Math.max(daysPast, 1)}d): Invoice ${invoice.invoiceNumber} — ${formatInr(bal)}`;
    opening = `This is a follow-up reminder (#${nextNo}) regarding Invoice ${invoice.invoiceNumber} dated ${formatDisplayDate(invoice.issueDate)}, which was due on ${formatDisplayDate(invoice.dueDate)} (${Math.max(daysPast, 1)} day(s) overdue).`;
  } else if (daysPast === 0) {
    subject = `Payment Reminder #${nextNo} (Due Today): Invoice ${invoice.invoiceNumber} — ${formatInr(bal)}`;
    opening = `This is a kind reminder (#${nextNo}) that Invoice ${invoice.invoiceNumber} dated ${formatDisplayDate(invoice.issueDate)} is due for payment today (${formatDisplayDate(invoice.dueDate)}).`;
  } else {
    subject = `Gentle Payment Reminder #${nextNo}: Invoice ${invoice.invoiceNumber} — ${formatInr(bal)} Due ${formatDisplayDate(invoice.dueDate)}`;
    opening = `This is a gentle reminder (#${nextNo}) regarding Invoice ${invoice.invoiceNumber} dated ${formatDisplayDate(invoice.issueDate)}, due on ${formatDisplayDate(invoice.dueDate)}.`;
  }

  const lines = [
    `Dear ${greeting},`,
    '',
    opening,
    '',
    'Invoice Summary:',
    `• Invoice No.: ${invoice.invoiceNumber}`,
    `• Financial Year: ${invoice.financialYear || currentFinancialYear()}`,
    `• Issue Date: ${formatDisplayDate(invoice.issueDate)}`,
    `• Due Date: ${formatDisplayDate(invoice.dueDate)}`,
    ...(reimbTotal > 0
      ? [
          `• Professional Fees: ${formatInr(feeTotal)}`,
          `• Reimbursements (Non-GST): ${formatInr(reimbTotal)}`,
        ]
      : []),
    `• Grand Total: ${formatInr(invoice.grandTotalPaise)}`,
    ...(settled > 0 ? [`• Received / TDS Adjusted: ${formatInr(settled)}`] : []),
    `• Balance Payable: ${formatInr(bal)}`,
  ];

  const items = Array.isArray(invoice.items) ? invoice.items : [];
  if (items.length) {
    lines.push('', 'Services Billed:');
    items.forEach((it, idx) => {
      const p = it.period ? ` (${it.period})` : '';
      lines.push(`  ${idx + 1}. ${it.description || 'Professional Service'}${p} — ${formatInr(it.totalPaise || 0)}`);
    });
  }

  const bankLines = [];
  if (firm?.bankName) bankLines.push(`Bank: ${firm.bankName}`);
  if (firm?.accountNo) bankLines.push(`Account No.: ${firm.accountNo}`);
  if (firm?.ifscCode) bankLines.push(`IFSC Code: ${firm.ifscCode}`);
  if (firm?.upiId) bankLines.push(`UPI ID: ${firm.upiId}`);
  if (bankLines.length && bal > 0) {
    lines.push('', 'Payment / Remittance Details:', ...bankLines);
  }

  lines.push(
    '',
    'Kindly share the UTR / payment reference once paid so we can issue your receipt and stop further reminders. If you have already remitted this amount, please disregard this reminder and reply with the remittance details.',
    '',
    'Regards,',
    signatory,
    firmName,
    firm?.phone ? `Ph: ${firm.phone} | Email: ${supportEmail}` : `Email: ${supportEmail}`
  );

  return {
    to,
    cc: supportEmail,
    subject,
    body: lines.join('\n'),
    toneUsed: tone,
    daysPast,
  };
}

export function downloadCsv(filename, headers, rows) {
  const esc = (v) => {
    const s = String(v ?? '');
    return /[",\r\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const csv = [headers.map(esc).join(','), ...rows.map((r) => r.map(esc).join(','))].join('\r\n');
  const blob = new Blob(['\uFEFF' + csv], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = el('a', { href: url, download: filename });
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function buildClientLedger(client, allInvoices, allPayments, fyFilter = '') {
  const invs = allInvoices
    .filter((i) => i.clientId === client.id && i.status !== 'CANCELLED' && i.status !== 'DRAFT')
    .filter((i) => !fyFilter || i.financialYear === fyFilter);
  const invIds = new Set(invs.map((i) => i.id));
  const pays = allPayments.filter((p) => p.clientId === client.id && (!fyFilter || invIds.has(p.invoiceId)));

  const raw = [];
  for (const inv of invs) {
    raw.push({
      date: inv.issueDate,
      order: 0,
      type: 'INVOICE',
      reference: inv.invoiceNumber,
      particulars: inv.items?.[0]?.description || 'Professional Fees',
      debitPaise: Number(inv.grandTotalPaise || 0),
      creditPaise: 0,
    });
  }
  for (const pay of pays) {
    const settled = Number(pay.amountReceivedPaise || 0) + Number(pay.tdsDeductedPaise || 0);
    const parts = [pay.paymentMode];
    if (pay.referenceNo) parts.push(`Ref ${pay.referenceNo}`);
    if (Number(pay.tdsDeductedPaise || 0) > 0) parts.push(`TDS ${formatInr(pay.tdsDeductedPaise, false)}`);
    raw.push({
      date: pay.paymentDate,
      order: 1,
      type: 'PAYMENT',
      reference: `RCP / ${pay.invoiceNumber}`,
      particulars: parts.join(' • '),
      debitPaise: 0,
      creditPaise: settled,
    });
  }

  raw.sort((a, b) => (a.date || '').localeCompare(b.date || '') || a.order - b.order);
  let running = 0;
  const entries = raw.map((e) => {
    running += e.debitPaise - e.creditPaise;
    return { ...e, runningBalancePaise: running };
  });

  const totalBilled = invs.reduce((s, i) => s + Number(i.grandTotalPaise || 0), 0);
  const totalReceived = pays.reduce((s, p) => s + Number(p.amountReceivedPaise || 0), 0);
  const totalTds = pays.reduce((s, p) => s + Number(p.tdsDeductedPaise || 0), 0);
  return {
    client,
    periodLabel: fyFilter || 'All Financial Years',
    entries,
    totalBilledPaise: totalBilled,
    totalReceivedPaise: totalReceived,
    totalTdsPaise: totalTds,
    closingBalancePaise: Math.max(0, totalBilled - totalReceived - totalTds),
  };
}
