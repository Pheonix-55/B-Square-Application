// Real-time Firebase Auth & Firestore Two-Way Sync Engine (shared with Android app)

import { initializeApp } from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-app.js';
import {
  getAuth,
  getRedirectResult,
  GoogleAuthProvider,
  onAuthStateChanged,
  signInWithPopup,
  signInWithRedirect,
  signOut,
} from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-auth.js';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  getFirestore,
  onSnapshot,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  writeBatch,
} from 'https://www.gstatic.com/firebasejs/11.6.0/firebase-firestore.js';

import {
  addDaysIso,
  addMonthsIso,
  buildInviteDocId,
  currentFinancialYear,
  getUserRoleMeta,
  isValidMemberKey,
  normalizeEmail,
  normalizePhoneE164,
  RETAINER_FREQUENCIES,
  todayIso,
  USER_ROLES,
} from './utils.js';

export const SUPER_ADMIN_EMAIL = 'balathegreat5599@gmail.com';

let firebaseApp = null;
let auth = null;
let db = null;
let serverConfig = null;

export async function initFirebaseFromServer() {
  const res = await fetch('/api/client-config', { cache: 'no-store' });
  const cfg = await res.json();
  serverConfig = cfg;
  if (!cfg.ready || !cfg.firebase?.apiKey || !cfg.firebase?.projectId) {
    throw new Error(cfg.error || 'Firebase configuration not found on the Windows companion server.');
  }
  firebaseApp = initializeApp(cfg.firebase);
  auth = getAuth(firebaseApp);
  db = cfg.databaseId && cfg.databaseId !== '(default)'
    ? getFirestore(firebaseApp, cfg.databaseId)
    : getFirestore(firebaseApp);
  return cfg;
}

export function getServerConfig() {
  return serverConfig;
}

export function watchAuthState(callback) {
  return onAuthStateChanged(auth, callback);
}

export async function completeRedirectSignIn() {
  if (!auth) return null;
  const result = await getRedirectResult(auth);
  return result?.user || null;
}

export async function signInGoogle() {
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: 'select_account' });
  try {
    const result = await signInWithPopup(auth, provider);
    return result.user;
  } catch (err) {
    if (err?.code === 'auth/popup-blocked') {
      await signInWithRedirect(auth, provider);
      return null;
    }
    throw err;
  }
}

export async function signOutGoogle() {
  await signOut(auth);
}

export function computeRolePermissions(role) {
  const meta = getUserRoleMeta(role);
  const r = meta.value;
  return {
    role: r,
    label: meta.label,
    summary: meta.summary,
    powers: meta.powers,
    capabilities: meta.capabilities,
    isAdmin: r === 'ADMIN',
    canManageTeam: r === 'ADMIN',
    canEditFirmSettings: r === 'ADMIN',
    canApproveExpenses: r === 'ADMIN',
    canManageBilling: r === 'ADMIN' || r === 'ACCOUNTANT' || r === 'MANAGER',
    canRecordPayments: r === 'ADMIN' || r === 'ACCOUNTANT',
    canSubmitExpense: r === 'ADMIN' || r === 'ACCOUNTANT' || r === 'MANAGER' || r === 'STAFF',
  };
}

export async function loadAvailableWorkspaces(user) {
  const email = (user.email || '').trim().toLowerCase();
  const isSuper = email === SUPER_ADMIN_EMAIL;
  const workspaces = [
    {
      ownerUid: user.uid,
      firmName: 'B Square and Associates (My Practice)',
      role: 'ADMIN',
      isPersonal: true,
    },
  ];
  try {
    const firmSnap = await getDoc(doc(db, 'users', user.uid, 'firmProfile', 'default'));
    if (firmSnap.exists() && firmSnap.data()?.firmName) {
      workspaces[0].firmName = firmSnap.data().firmName;
    }
  } catch {
    // Personal workspace may not have firmProfile initialized yet
  }

  if (email) {
    try {
      const q = query(collection(db, 'memberInvites'), where('memberKey', '==', email));
      const snap = await getDocs(q);
      snap.forEach((d) => {
        const data = d.data();
        if (data?.active && data.workspaceOwnerId && data.workspaceOwnerId !== user.uid) {
          workspaces.push({
            ownerUid: data.workspaceOwnerId,
            firmName: data.firmName || 'Shared Practice Workspace',
            role: isSuper ? 'ADMIN' : (data.role || 'VIEWER'),
            isPersonal: false,
          });
        }
      });
    } catch {
      // Ignore if no shared invites exist
    }
  }
  return workspaces;
}

export function defaultFirmProfile(ownerUid) {
  return {
    userId: ownerUid,
    firmName: 'B Square and Associates',
    subtitle: 'Tax & Management Services',
    partnerName: 'Balamuruga B',
    membershipNo: '',
    frn: '',
    gstin: '',
    pan: '',
    address: '',
    stateName: 'Tamil Nadu',
    stateCode: '33',
    phone: '',
    email: 'bsquareandassociates@gmail.com',
    bankName: '',
    accountNo: '',
    ifscCode: '',
    upiId: '',
    invoicePrefix: 'BSA/26-27/',
    nextInvoiceNumber: 1,
    defaultGstPercent: 18,
    defaultPaymentTerms: 'Payment due within 15 days from invoice date.',
    gstEnabled: false,
    autoEmailOnIssue: false,
    defaultReminderEnabled: true,
    defaultReminderIntervalDays: 7,
    _exists: false,
  };
}

export function subscribeWorkspace(ownerUid, handlers) {
  const unsubs = [];

  unsubs.push(
    onSnapshot(
      doc(db, 'users', ownerUid, 'firmProfile', 'default'),
      (snap) => {
        if (snap.exists()) {
          handlers.onFirmProfile({ ...defaultFirmProfile(ownerUid), ...snap.data(), _exists: true });
        } else {
          handlers.onFirmProfile(defaultFirmProfile(ownerUid));
        }
      },
      (err) => handlers.onError?.(err)
    )
  );

  const watchCol = (name, key) => {
    unsubs.push(
      onSnapshot(
        collection(db, 'users', ownerUid, name),
        (snap) => {
          const items = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
          handlers.onCollection(key, items);
        },
        (err) => handlers.onError?.(err)
      )
    );
  };

  watchCol('clients', 'clients');
  watchCol('invoices', 'invoices');
  watchCol('payments', 'payments');
  watchCol('expenses', 'expenses');
  watchCol('recurringRetainers', 'retainers');
  watchCol('teamMembers', 'teamMembers');

  return () => unsubs.forEach((u) => { try { u(); } catch { /* noop */ } });
}

export function computeInvoiceTotals(rawItems, taxMode, discountPaiseInput = 0, rawReimbursements = []) {
  const isGst = taxMode !== 'NON_GST';
  const items = rawItems.map((it) => {
    const qty = Math.max(1, Number(it.quantity || 1));
    const rate = Math.max(0, Math.round(Number(it.ratePaise || 0)));
    const itemDisc = Math.max(0, Math.round(Number(it.discountPaise || 0)));
    const gstPct = isGst ? Math.min(28, Math.max(0, Math.round(Number(it.gstPercent || 0)))) : 0;
    const gross = Math.round(qty * rate);
    const taxable = Math.max(0, gross - Math.min(gross, itemDisc));
    const tax = isGst ? Math.round((taxable * gstPct) / 100) : 0;
    return {
      description: String(it.description || '').trim().slice(0, 200),
      sacCode: String(it.sacCode || '998231').trim().slice(0, 20),
      period: String(it.period || '').trim().slice(0, 60),
      quantity: qty,
      ratePaise: rate,
      discountPaise: Math.min(gross, itemDisc),
      gstPercent: gstPct,
      taxablePaise: taxable,
      taxPaise: tax,
      totalPaise: taxable + tax,
    };
  });

  const reimbursements = (Array.isArray(rawReimbursements) ? rawReimbursements : [])
    .map((r) => ({
      description: String(r?.description || '').trim().slice(0, 200),
      category: String(r?.category || 'Statutory / Govt Fee').trim().slice(0, 60),
      referenceNo: String(r?.referenceNo || '').trim().slice(0, 80),
      amountPaise: Math.max(0, Math.round(Number(r?.amountPaise || 0))),
    }))
    .filter((r) => r.description && r.amountPaise > 0)
    .slice(0, 20);
  const reimbursementPaise = reimbursements.reduce((s, r) => s + r.amountPaise, 0);

  const rawSubtotal = items.reduce((s, x) => s + x.taxablePaise, 0);
  const disc = Math.min(rawSubtotal, Math.max(0, Math.round(Number(discountPaiseInput || 0))));
  const subtotal = Math.max(0, rawSubtotal - disc);

  let totalTax = 0;
  if (isGst && rawSubtotal > 0) {
    const ratio = subtotal / rawSubtotal;
    totalTax = Math.round(items.reduce((s, x) => s + x.taxPaise, 0) * ratio);
  }
  const cgst = taxMode === 'INTRA_STATE' ? Math.floor(totalTax / 2) : 0;
  const sgst = taxMode === 'INTRA_STATE' ? totalTax - cgst : 0;
  const igst = taxMode === 'INTER_STATE' ? totalTax : 0;
  const grandTotal = subtotal + totalTax + reimbursementPaise;

  return {
    items,
    discountPaise: disc,
    reimbursements,
    reimbursementPaise,
    subtotalPaise: subtotal,
    cgstPaise: cgst,
    sgstPaise: sgst,
    igstPaise: igst,
    totalTaxPaise: totalTax,
    grandTotalPaise: grandTotal,
  };
}

export function formatSerialInvoiceNumber(firmProfile, seqNumber) {
  const prefix = (firmProfile?.invoicePrefix || 'BSA/26-27/').trim() || 'BSA/26-27/';
  const num = Math.max(1, Math.round(Number(seqNumber || firmProfile?.nextInvoiceNumber || 1)));
  return `${prefix}${String(num).padStart(4, '0')}`;
}

export async function ensureFirmProfileExists(ownerUid, firmProfile) {
  const ref = doc(db, 'users', ownerUid, 'firmProfile', 'default');
  const snap = await getDoc(ref);
  if (snap.exists()) return snap.data();
  const base = defaultFirmProfile(ownerUid);
  const merged = { ...base, ...(firmProfile || {}) };
  delete merged._exists;
  const payload = {
    userId: ownerUid,
    firmName: String(merged.firmName || 'B Square and Associates').slice(0, 120),
    subtitle: String(merged.subtitle || 'Tax & Management Services').slice(0, 100),
    partnerName: String(merged.partnerName || 'Balamuruga B').slice(0, 100),
    membershipNo: String(merged.membershipNo || '').slice(0, 40),
    frn: String(merged.frn || '').slice(0, 40),
    gstin: String(merged.gstin || '').slice(0, 20),
    pan: String(merged.pan || '').slice(0, 20),
    address: String(merged.address || '').slice(0, 300),
    stateName: String(merged.stateName || 'Tamil Nadu').slice(0, 60),
    stateCode: String(merged.stateCode || '33').slice(0, 5),
    phone: String(merged.phone || '').slice(0, 30),
    email: String(merged.email || 'bsquareandassociates@gmail.com').slice(0, 120),
    bankName: String(merged.bankName || '').slice(0, 100),
    accountNo: String(merged.accountNo || '').slice(0, 40),
    ifscCode: String(merged.ifscCode || '').slice(0, 20),
    upiId: String(merged.upiId || '').slice(0, 100),
    invoicePrefix: String(merged.invoicePrefix || 'BSA/26-27/').slice(0, 30),
    nextInvoiceNumber: Math.max(1, Math.min(999999, Math.round(Number(merged.nextInvoiceNumber || 1)))),
    defaultGstPercent: Math.max(0, Math.min(28, Math.round(Number(merged.defaultGstPercent || 18)))),
    defaultPaymentTerms: String(merged.defaultPaymentTerms || '').slice(0, 200),
    gstEnabled: Boolean(merged.gstEnabled),
    autoEmailOnIssue: Boolean(merged.autoEmailOnIssue),
    defaultReminderEnabled: merged.defaultReminderEnabled !== false,
    defaultReminderIntervalDays: Math.max(1, Math.min(30, Math.round(Number(merged.defaultReminderIntervalDays || 7)))),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
  await setDoc(ref, payload);
  return payload;
}

export async function saveFirmProfile(ownerUid, form, existing) {
  const ref = doc(db, 'users', ownerUid, 'firmProfile', 'default');
  const fields = {
    firmName: String(form.firmName || 'B Square and Associates').trim().slice(0, 120) || 'B Square and Associates',
    subtitle: String(form.subtitle || 'Tax & Management Services').trim().slice(0, 100),
    partnerName: String(form.partnerName || '').trim().slice(0, 100),
    membershipNo: String(form.membershipNo || '').trim().slice(0, 40),
    frn: String(form.frn || '').trim().toUpperCase().slice(0, 40),
    gstin: form.gstEnabled ? String(form.gstin || '').trim().toUpperCase().slice(0, 20) : '',
    pan: String(form.pan || '').trim().toUpperCase().slice(0, 20),
    address: String(form.address || '').trim().slice(0, 300),
    stateName: String(form.stateName || 'Tamil Nadu').trim().slice(0, 60),
    stateCode: String(form.stateCode || '33').trim().slice(0, 5),
    phone: String(form.phone || '').trim().slice(0, 30),
    email: String(form.email || 'bsquareandassociates@gmail.com').trim().slice(0, 120),
    bankName: String(form.bankName || '').trim().slice(0, 100),
    accountNo: String(form.accountNo || '').trim().slice(0, 40),
    ifscCode: String(form.ifscCode || '').trim().toUpperCase().slice(0, 20),
    upiId: String(form.upiId || '').trim().slice(0, 100),
    invoicePrefix: String(form.invoicePrefix || 'BSA/26-27/').trim().slice(0, 30) || 'BSA/26-27/',
    nextInvoiceNumber: Math.max(1, Math.min(999999, Math.round(Number(form.nextInvoiceNumber || 1)))),
    defaultGstPercent: form.gstEnabled ? Math.max(0, Math.min(28, Math.round(Number(form.defaultGstPercent || 18)))) : 0,
    defaultPaymentTerms: String(form.defaultPaymentTerms || '').trim().slice(0, 200),
    gstEnabled: Boolean(form.gstEnabled),
    autoEmailOnIssue: Boolean(form.autoEmailOnIssue),
    defaultReminderEnabled: Boolean(form.defaultReminderEnabled),
    defaultReminderIntervalDays: Math.max(1, Math.min(30, Math.round(Number(form.defaultReminderIntervalDays || 7)))),
    updatedAt: serverTimestamp(),
  };

  if (existing?._exists) {
    await updateDoc(ref, fields);
  } else {
    await setDoc(ref, { userId: ownerUid, ...fields, createdAt: serverTimestamp() });
  }
}

export async function saveClient(ownerUid, form, existingId = null) {
  const fields = {
    name: String(form.name || '').trim().slice(0, 150),
    entityType: form.entityType || 'PRIVATE_LIMITED',
    contactPerson: String(form.contactPerson || '').trim().slice(0, 100),
    phone: String(form.phone || '').trim().slice(0, 30),
    email: String(form.email || '').trim().slice(0, 120),
    address: String(form.address || '').trim().slice(0, 300),
    gstin: String(form.gstin || '').trim().toUpperCase().slice(0, 20),
    pan: String(form.pan || '').trim().toUpperCase().slice(0, 20),
    stateName: String(form.stateName || 'Tamil Nadu').trim().slice(0, 60),
    stateCode: String(form.stateCode || '33').trim().slice(0, 5),
    notes: String(form.notes || '').trim().slice(0, 400),
    active: form.active !== false,
    updatedAt: serverTimestamp(),
  };
  if (!fields.name) throw new Error('Client name is required.');

  if (existingId) {
    await updateDoc(doc(db, 'users', ownerUid, 'clients', existingId), fields);
    return existingId;
  }
  const ref = doc(collection(db, 'users', ownerUid, 'clients'));
  await setDoc(ref, { userId: ownerUid, ...fields, createdAt: serverTimestamp() });
  return ref.id;
}

export async function deleteClient(ownerUid, clientId) {
  await deleteDoc(doc(db, 'users', ownerUid, 'clients', clientId));
}

export async function saveInvoice(ownerUid, firmProfile, form, client, existingInvoice = null) {
  if (!client?.id) throw new Error('Please select a client.');
  if (!form.items?.length) throw new Error('Add at least one service line item.');

  const taxMode = form.taxMode || (firmProfile?.gstEnabled ? 'INTRA_STATE' : 'NON_GST');
  const invoiceType = taxMode === 'NON_GST' ? 'BILL_OF_SUPPLY' : 'TAX_INVOICE';
  const totals = computeInvoiceTotals(form.items, taxMode, form.discountPaise || 0, form.reimbursements || []);
  if (totals.grandTotalPaise <= 0) throw new Error('Invoice total must be greater than ₹0.');

  const status = form.status === 'DRAFT' ? 'DRAFT' : 'ISSUED';
  const baseFields = {
    invoiceNumber: String(form.invoiceNumber || '').trim().slice(0, 50),
    invoiceType,
    clientId: client.id,
    clientName: String(client.name || '').slice(0, 150),
    clientEmail: String(form.clientEmail ?? client.email ?? '').trim().slice(0, 120),
    clientGstin: String(client.gstin || '').slice(0, 20),
    clientPan: String(client.pan || '').slice(0, 20),
    clientAddress: String(client.address || '').slice(0, 300),
    clientStateName: String(client.stateName || '').slice(0, 60),
    clientStateCode: String(client.stateCode || '').slice(0, 5),
    financialYear: String(form.financialYear || currentFinancialYear()).slice(0, 30),
    issueDate: form.issueDate || todayIso(),
    dueDate: form.dueDate || addDaysIso(form.issueDate || todayIso(), 15),
    taxMode,
    ...totals,
    status,
    notes: String(form.notes || '').trim().slice(0, 500),
    reminderEnabled: form.reminderEnabled !== false,
    reminderIntervalDays: Math.max(1, Math.min(30, Math.round(Number(form.reminderIntervalDays || 7)))),
    updatedAt: serverTimestamp(),
  };

  if (existingInvoice?.id) {
    await updateDoc(doc(db, 'users', ownerUid, 'invoices', existingInvoice.id), baseFields);
    return existingInvoice.id;
  }

  const firmRef = doc(db, 'users', ownerUid, 'firmProfile', 'default');
  const liveFirm = await ensureFirmProfileExists(ownerUid, firmProfile);
  const nextSerial = Math.max(1, Math.round(Number(liveFirm.nextInvoiceNumber || 1)));
  if (!baseFields.invoiceNumber) {
    baseFields.invoiceNumber = formatSerialInvoiceNumber(liveFirm, nextSerial);
  }

  const invRef = doc(collection(db, 'users', ownerUid, 'invoices'));
  const batch = writeBatch(db);
  batch.set(invRef, {
    userId: ownerUid,
    ...baseFields,
    amountPaidPaise: 0,
    tdsDeductedPaise: 0,
    initialEmailSentDate: '',
    lastReminderSentDate: '',
    reminderCount: 0,
    createdAt: serverTimestamp(),
  });
  batch.update(firmRef, {
    nextInvoiceNumber: Math.min(999999, nextSerial + 1),
    updatedAt: serverTimestamp(),
  });
  await batch.commit();
  return invRef.id;
}

export async function issueDraftInvoice(ownerUid, invoiceId) {
  await updateDoc(doc(db, 'users', ownerUid, 'invoices', invoiceId), {
    status: 'ISSUED',
    updatedAt: serverTimestamp(),
  });
}

export async function cancelInvoice(ownerUid, invoiceId) {
  await updateDoc(doc(db, 'users', ownerUid, 'invoices', invoiceId), {
    status: 'CANCELLED',
    reminderEnabled: false,
    updatedAt: serverTimestamp(),
  });
}

export async function deleteInvoice(ownerUid, invoiceId) {
  await deleteDoc(doc(db, 'users', ownerUid, 'invoices', invoiceId));
}

export async function recordPayment(ownerUid, invoice, form) {
  const amt = Math.max(0, Math.round(Number(form.amountReceivedPaise || 0)));
  const tds = Math.max(0, Math.round(Number(form.tdsDeductedPaise || 0)));
  if (amt + tds <= 0) throw new Error('Enter payment amount or TDS amount.');

  const newPaid = Number(invoice.amountPaidPaise || 0) + amt;
  const newTds = Number(invoice.tdsDeductedPaise || 0) + tds;
  const grand = Number(invoice.grandTotalPaise || 0);
  if (newPaid + newTds > grand) {
    throw new Error('Payment + TDS exceeds the remaining invoice balance.');
  }

  const fullyPaid = newPaid + newTds >= grand;
  const newStatus = fullyPaid ? 'PAID' : 'PARTIALLY_PAID';
  const payRef = doc(collection(db, 'users', ownerUid, 'payments'));
  const invRef = doc(db, 'users', ownerUid, 'invoices', invoice.id);

  const batch = writeBatch(db);
  batch.set(payRef, {
    userId: ownerUid,
    invoiceId: invoice.id,
    invoiceNumber: String(invoice.invoiceNumber || '').slice(0, 50),
    clientId: invoice.clientId,
    clientName: String(invoice.clientName || '').slice(0, 150),
    amountReceivedPaise: amt,
    tdsDeductedPaise: tds,
    paymentMode: form.paymentMode || 'NEFT_RTGS',
    referenceNo: String(form.referenceNo || '').trim().slice(0, 80),
    paymentDate: form.paymentDate || todayIso(),
    notes: String(form.notes || '').trim().slice(0, 300),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  batch.update(invRef, {
    amountPaidPaise: newPaid,
    tdsDeductedPaise: newTds,
    status: newStatus,
    reminderEnabled: fullyPaid ? false : Boolean(invoice.reminderEnabled),
    updatedAt: serverTimestamp(),
  });
  await batch.commit();
  return payRef.id;
}

export async function undoPayment(ownerUid, invoice, payment) {
  if (!invoice?.id || !payment?.id) throw new Error('Missing invoice or payment receipt.');
  const oldPaid = Number(invoice.amountPaidPaise || 0);
  const oldTds = Number(invoice.tdsDeductedPaise || 0);
  const newPaid = Math.max(0, oldPaid - Math.max(0, Math.round(Number(payment.amountReceivedPaise || 0))));
  const newTds = Math.max(0, oldTds - Math.max(0, Math.round(Number(payment.tdsDeductedPaise || 0))));
  const newSettled = newPaid + newTds;
  if (newSettled >= oldPaid + oldTds) {
    throw new Error('Could not reverse this payment receipt.');
  }
  const newStatus = newSettled === 0 ? 'ISSUED' : 'PARTIALLY_PAID';
  const payRef = doc(db, 'users', ownerUid, 'payments', payment.id);
  const invRef = doc(db, 'users', ownerUid, 'invoices', invoice.id);
  const batch = writeBatch(db);
  batch.delete(payRef);
  const invUpdate = {
    amountPaidPaise: newPaid,
    tdsDeductedPaise: newTds,
    status: newStatus,
    updatedAt: serverTimestamp(),
  };
  if (invoice.status === 'PAID') invUpdate.reminderEnabled = true;
  batch.update(invRef, invUpdate);
  await batch.commit();
  return newStatus;
}

export async function resetInvoiceToUnpaid(ownerUid, invoice, payments = []) {
  if (!invoice?.id) throw new Error('Missing invoice ID.');
  const invRef = doc(db, 'users', ownerUid, 'invoices', invoice.id);
  const batch = writeBatch(db);
  (Array.isArray(payments) ? payments : []).forEach((p) => {
    if (p?.id) batch.delete(doc(db, 'users', ownerUid, 'payments', p.id));
  });
  batch.update(invRef, {
    amountPaidPaise: 0,
    tdsDeductedPaise: 0,
    status: 'ISSUED',
    reminderEnabled: true,
    updatedAt: serverTimestamp(),
  });
  await batch.commit();
}

export async function logReminderSent(ownerUid, invoice, clientEmail = '') {
  const today = todayIso();
  const nextCount = Math.min(1000, Number(invoice.reminderCount || 0) + 1);
  await updateDoc(doc(db, 'users', ownerUid, 'invoices', invoice.id), {
    clientEmail: String(clientEmail || invoice.clientEmail || '').trim().slice(0, 120),
    reminderEnabled: Boolean(invoice.reminderEnabled !== false),
    reminderIntervalDays: Math.max(1, Math.min(30, Math.round(Number(invoice.reminderIntervalDays || 7)))),
    initialEmailSentDate: invoice.initialEmailSentDate || today,
    lastReminderSentDate: today,
    reminderCount: nextCount,
    updatedAt: serverTimestamp(),
  });
}

export async function setInvoiceReminderConfig(ownerUid, invoice, { reminderEnabled, reminderIntervalDays } = {}) {
  if (!invoice?.id) throw new Error('Missing invoice ID.');
  await updateDoc(doc(db, 'users', ownerUid, 'invoices', invoice.id), {
    reminderEnabled: reminderEnabled !== undefined ? Boolean(reminderEnabled) : Boolean(invoice.reminderEnabled !== false),
    reminderIntervalDays: Math.max(1, Math.min(30, Math.round(Number(reminderIntervalDays ?? invoice.reminderIntervalDays ?? 7)))),
    updatedAt: serverTimestamp(),
  });
}

export async function saveExpense(ownerUid, user, form, existing = null) {
  const amount = Math.max(0, Math.round(Number(form.amountPaise || 0)));
  const gst = Math.min(amount, Math.max(0, Math.round(Number(form.gstPaise || 0))));
  if (!String(form.title || '').trim()) throw new Error('Expense title is required.');
  if (amount <= 0) throw new Error('Expense amount must be greater than ₹0.');

  const common = {
    title: String(form.title).trim().slice(0, 160),
    category: form.category || 'OFFICE_OVERHEAD',
    vendorName: String(form.vendorName || '').trim().slice(0, 120),
    clientId: String(form.clientId || '').slice(0, 128),
    clientName: String(form.clientName || '').slice(0, 150),
    amountPaise: amount,
    gstPaise: gst,
    expenseDate: form.expenseDate || todayIso(),
    paymentMode: form.paymentMode || 'UPI',
    referenceNo: String(form.referenceNo || '').trim().slice(0, 80),
    notes: String(form.notes || '').trim().slice(0, 400),
    updatedAt: serverTimestamp(),
  };

  if (existing?.id) {
    await updateDoc(doc(db, 'users', ownerUid, 'expenses', existing.id), common);
    return existing.id;
  }

  const ref = doc(collection(db, 'users', ownerUid, 'expenses'));
  await setDoc(ref, {
    userId: ownerUid,
    ...common,
    status: 'PENDING',
    submittedByUid: user.uid,
    submittedByName: String(user.displayName || user.email || 'Team Member').slice(0, 100),
    submittedByEmail: String(user.email || '').slice(0, 120),
    reviewedByUid: '',
    reviewedByName: '',
    reviewedDate: '',
    approvalNotes: '',
    createdAt: serverTimestamp(),
  });
  return ref.id;
}

export async function reviewExpense(ownerUid, user, expenseId, approve, notes = '') {
  await updateDoc(doc(db, 'users', ownerUid, 'expenses', expenseId), {
    status: approve ? 'APPROVED' : 'REJECTED',
    reviewedByUid: user.uid,
    reviewedByName: String(user.displayName || user.email || 'Admin').slice(0, 100),
    reviewedDate: todayIso(),
    approvalNotes: String(notes || '').trim().slice(0, 300),
    updatedAt: serverTimestamp(),
  });
}

export async function deleteExpense(ownerUid, expenseId) {
  await deleteDoc(doc(db, 'users', ownerUid, 'expenses', expenseId));
}

export async function saveRetainer(ownerUid, form, client, existing = null) {
  if (!client?.id) throw new Error('Please select a client.');
  if (!String(form.title || '').trim()) throw new Error('Retainer title is required.');
  if (!form.items?.length) throw new Error('Add at least one retainer service line.');

  const cleanedItems = form.items.map((it) => {
    const qty = Math.max(1, Number(it.quantity || 1));
    const rate = Math.max(0, Math.round(Number(it.ratePaise || 0)));
    const gstPct = Math.min(28, Math.max(0, Math.round(Number(it.gstPercent || 0))));
    const taxable = Math.round(qty * rate);
    return {
      description: String(it.description || '').trim().slice(0, 200),
      sacCode: String(it.sacCode || '998222').trim().slice(0, 20),
      period: String(it.period || '').trim().slice(0, 60),
      quantity: qty,
      ratePaise: rate,
      discountPaise: 0,
      gstPercent: gstPct,
      taxablePaise: taxable,
      taxPaise: 0,
      totalPaise: taxable,
    };
  });
  const subtotal = cleanedItems.reduce((s, x) => s + x.taxablePaise, 0);
  if (subtotal <= 0) throw new Error('Retainer subtotal must be greater than ₹0.');

  const fields = {
    title: String(form.title).trim().slice(0, 160),
    clientId: client.id,
    clientName: String(client.name || '').slice(0, 150),
    clientEmail: String(client.email || '').slice(0, 120),
    frequency: form.frequency || 'MONTHLY',
    nextRunDate: form.nextRunDate || todayIso(),
    lastGeneratedDate: existing?.lastGeneratedDate || '',
    dueDays: Math.max(0, Math.min(90, Math.round(Number(form.dueDays ?? 15)))),
    items: cleanedItems,
    subtotalPaise: subtotal,
    notes: String(form.notes || '').trim().slice(0, 500),
    active: form.active !== false,
    generatedCount: Math.max(0, Math.round(Number(existing?.generatedCount || 0))),
    updatedAt: serverTimestamp(),
  };

  if (existing?.id) {
    await updateDoc(doc(db, 'users', ownerUid, 'recurringRetainers', existing.id), fields);
    return existing.id;
  }
  const ref = doc(collection(db, 'users', ownerUid, 'recurringRetainers'));
  await setDoc(ref, { userId: ownerUid, ...fields, createdAt: serverTimestamp() });
  return ref.id;
}

export async function toggleRetainerActive(ownerUid, retainerId, active) {
  await updateDoc(doc(db, 'users', ownerUid, 'recurringRetainers', retainerId), {
    active: Boolean(active),
    updatedAt: serverTimestamp(),
  });
}

export async function deleteRetainer(ownerUid, retainerId) {
  await deleteDoc(doc(db, 'users', ownerUid, 'recurringRetainers', retainerId));
}

export async function generateInvoiceFromRetainer(ownerUid, retainer, client, firmProfile, issueImmediately) {
  if (!client?.id) throw new Error('Client record for this retainer was not found.');
  const liveFirm = await ensureFirmProfileExists(ownerUid, firmProfile);
  const nextSerial = Math.max(1, Math.round(Number(liveFirm.nextInvoiceNumber || 1)));
  const invNumber = formatSerialInvoiceNumber(liveFirm, nextSerial);
  const issueDate = todayIso();
  const dueDate = addDaysIso(issueDate, Number(retainer.dueDays ?? 15));

  const gstEnabled = Boolean(liveFirm.gstEnabled);
  let taxMode = 'NON_GST';
  if (gstEnabled) {
    const firmState = String(liveFirm.stateCode || '').trim();
    const clientState = String(client.stateCode || '').trim();
    taxMode = firmState && clientState && firmState !== clientState ? 'INTER_STATE' : 'INTRA_STATE';
  }
  const totals = computeInvoiceTotals(retainer.items || [], taxMode, 0);
  const freq = RETAINER_FREQUENCIES.find((f) => f.value === retainer.frequency) || RETAINER_FREQUENCIES[0];
  const nextRun = addMonthsIso(retainer.nextRunDate || issueDate, freq.months);

  const invRef = doc(collection(db, 'users', ownerUid, 'invoices'));
  const firmRef = doc(db, 'users', ownerUid, 'firmProfile', 'default');
  const retRef = doc(db, 'users', ownerUid, 'recurringRetainers', retainer.id);

  const batch = writeBatch(db);
  batch.set(invRef, {
    userId: ownerUid,
    invoiceNumber: invNumber,
    invoiceType: taxMode === 'NON_GST' ? 'BILL_OF_SUPPLY' : 'TAX_INVOICE',
    clientId: client.id,
    clientName: String(client.name || '').slice(0, 150),
    clientEmail: String(client.email || retainer.clientEmail || '').slice(0, 120),
    clientGstin: String(client.gstin || '').slice(0, 20),
    clientPan: String(client.pan || '').slice(0, 20),
    clientAddress: String(client.address || '').slice(0, 300),
    clientStateName: String(client.stateName || '').slice(0, 60),
    clientStateCode: String(client.stateCode || '').slice(0, 5),
    financialYear: currentFinancialYear(),
    issueDate,
    dueDate,
    taxMode,
    ...totals,
    amountPaidPaise: 0,
    tdsDeductedPaise: 0,
    status: issueImmediately ? 'ISSUED' : 'DRAFT',
    notes: String(retainer.notes || liveFirm.defaultPaymentTerms || '').slice(0, 500),
    reminderEnabled: liveFirm.defaultReminderEnabled !== false,
    reminderIntervalDays: Math.max(1, Math.min(30, Math.round(Number(liveFirm.defaultReminderIntervalDays || 7)))),
    initialEmailSentDate: '',
    lastReminderSentDate: '',
    reminderCount: 0,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  batch.update(firmRef, {
    nextInvoiceNumber: Math.min(999999, nextSerial + 1),
    updatedAt: serverTimestamp(),
  });
  batch.update(retRef, {
    lastGeneratedDate: issueDate,
    nextRunDate: nextRun,
    generatedCount: Math.min(10000, Number(retainer.generatedCount || 0) + 1),
    updatedAt: serverTimestamp(),
  });
  await batch.commit();
  return invNumber;
}

export async function saveTeamMember(ownerUid, currentUser, firmProfile, form, existingMemberKey = null) {
  if (!ownerUid || !currentUser?.uid) throw new Error('Sign in required to manage team members.');
  const cleanName = String(form.displayName || '').trim().slice(0, 100);
  if (!cleanName) throw new Error('Team member name is required.');

  const cleanEmail = normalizeEmail(form.email);
  const cleanPhone = normalizePhoneE164(form.phone);
  if (cleanEmail.length < 3 && cleanPhone.length < 7) {
    throw new Error('Enter a valid Google email or mobile number.');
  }

  const memberKey = (existingMemberKey && String(existingMemberKey).trim())
    ? String(existingMemberKey).trim()
    : (cleanEmail || cleanPhone);

  if (!isValidMemberKey(memberKey)) {
    throw new Error('Invalid login email or phone format.');
  }

  const validRoles = new Set(USER_ROLES.map((r) => r.value));
  const safeRole = validRoles.has(form.role) ? form.role : 'STAFF';
  const active = form.active !== false;
  const safeFirmName = String(firmProfile?.firmName || 'B Square and Associates').trim().slice(0, 120) || 'B Square and Associates';

  const memberRef = doc(db, 'users', ownerUid, 'teamMembers', memberKey);
  const inviteRef = doc(db, 'memberInvites', buildInviteDocId(ownerUid, memberKey));
  const [existingSnap, existingInviteSnap] = await Promise.all([getDoc(memberRef), getDoc(inviteRef)]);

  const batch = writeBatch(db);
  if (existingSnap.exists()) {
    batch.update(memberRef, {
      displayName: cleanName,
      email: cleanEmail,
      phone: cleanPhone,
      role: safeRole,
      active,
      updatedAt: serverTimestamp(),
    });
  } else {
    batch.set(memberRef, {
      workspaceOwnerId: ownerUid,
      memberKey,
      displayName: cleanName,
      email: cleanEmail,
      phone: cleanPhone,
      role: safeRole,
      active,
      addedByUid: currentUser.uid,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  }

  if (existingInviteSnap.exists()) {
    batch.update(inviteRef, {
      firmName: safeFirmName,
      displayName: cleanName,
      role: safeRole,
      active,
      updatedAt: serverTimestamp(),
    });
  } else {
    batch.set(inviteRef, {
      workspaceOwnerId: ownerUid,
      memberKey,
      firmName: safeFirmName,
      displayName: cleanName,
      role: safeRole,
      active,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  }

  await batch.commit();
  return memberKey;
}

export async function removeTeamMember(ownerUid, memberKey) {
  if (!ownerUid || !isValidMemberKey(memberKey)) {
    throw new Error('Invalid team member key.');
  }
  const memberRef = doc(db, 'users', ownerUid, 'teamMembers', memberKey);
  const inviteRef = doc(db, 'memberInvites', buildInviteDocId(ownerUid, memberKey));
  const batch = writeBatch(db);
  batch.delete(memberRef);
  batch.delete(inviteRef);
  await batch.commit();
}

