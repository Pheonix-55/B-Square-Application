const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_owner_123";
const ACCOUNTANT_UID = "accountant_456";
const STAFF_UID = "staff_789";
const VIEWER_UID = "viewer_101";
const OUTSIDER_UID = "outsider_999";

const ACCOUNTANT_EMAIL = "priya.accountant@bsquare.in";
const STAFF_EMAIL = "arjun.staff@bsquare.in";
const VIEWER_EMAIL = "audit.viewer@bsquare.in";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function makeFirmProfile(uid, ts = pastDate()) {
  return {
    userId: uid,
    firmName: "B Square and Associates",
    subtitle: "Tax & Management Services",
    partnerName: "Bala",
    membershipNo: "BSA-01",
    frn: "UDYAM-MH-19-0012345",
    gstin: "27AABCB1234F1Z5",
    pan: "AABCB1234F",
    address: "402 Heritage Chambers, Mumbai",
    stateName: "Maharashtra",
    stateCode: "27",
    phone: "+91 98200 11223",
    email: "billing@bsquareassociates.in",
    bankName: "HDFC Bank",
    accountNo: "50200012345678",
    ifscCode: "HDFC0000060",
    upiId: "bsquare@hdfcbank",
    invoicePrefix: "BSA/26-27/",
    nextInvoiceNumber: 1,
    defaultGstPercent: 18,
    defaultPaymentTerms: "Payment due within 15 days.",
    gstEnabled: true,
    autoEmailOnIssue: true,
    defaultReminderEnabled: true,
    defaultReminderIntervalDays: 3,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeClient(uid, ts = pastDate()) {
  return {
    userId: uid,
    name: "Apex Precision Pvt Ltd",
    entityType: "PRIVATE_LIMITED",
    contactPerson: "Rohan Mehta",
    phone: "+91 98111 22334",
    email: "accounts@apexprecision.in",
    address: "MIDC Andheri East, Mumbai",
    gstin: "27AAACA5678K1Z2",
    pan: "AAACA5678K",
    stateName: "Maharashtra",
    stateCode: "27",
    notes: "Monthly GST Retainer",
    active: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makeExpense(ownerUid, submitterUid, ts = pastDate(), overrides = {}) {
  return {
    userId: ownerUid,
    title: "ROC Form Filing Challan",
    category: "STATUTORY_FEE",
    vendorName: "MCA Portal",
    clientId: "",
    clientName: "",
    amountPaise: 250000,
    gstPaise: 0,
    expenseDate: "2026-12-10",
    paymentMode: "UPI",
    referenceNo: "MCA2026121099",
    notes: "Government filing challan",
    status: "PENDING",
    submittedByUid: submitterUid,
    submittedByName: "Staff Member",
    submittedByEmail: STAFF_EMAIL,
    reviewedByUid: "",
    reviewedByName: "",
    reviewedDate: "",
    approvalNotes: "",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeTeamMember(ownerUid, memberKey, role, addedByUid, ts = pastDate(), overrides = {}) {
  return {
    workspaceOwnerId: ownerUid,
    memberKey,
    displayName: "Team Member",
    email: memberKey.includes("@") ? memberKey : "",
    phone: memberKey.startsWith("+") ? memberKey : "",
    role,
    active: true,
    addedByUid,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeMemberInvite(ownerUid, memberKey, role, ts = pastDate(), overrides = {}) {
  return {
    workspaceOwnerId: ownerUid,
    memberKey,
    firmName: "B Square and Associates",
    displayName: "Team Member",
    role,
    active: true,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied all collections including expenses and team", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ADMIN_UID}/expenses`).get());
  await assertFails(unauthDb.collection(`users/${ADMIN_UID}/teamMembers`).get());
  await assertFails(unauthDb.collection("memberInvites").get());
  await assertFails(unauthDb.doc(`users/${ADMIN_UID}/security/totp`).get());
});

test("RBAC team management: Admin adds Accountant (email), Staff (phone OTP), and Viewer; non-admins cannot escalate", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "balathegreat5599@gmail.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    adminDb.doc(`users/${ADMIN_UID}/firmProfile/default`).set(makeFirmProfile(ADMIN_UID))
  );

  // Admin adds Accountant by email + invite index
  await assertSucceeds(
    adminDb
      .doc(`users/${ADMIN_UID}/teamMembers/${ACCOUNTANT_EMAIL}`)
      .set(makeTeamMember(ADMIN_UID, ACCOUNTANT_EMAIL, "ACCOUNTANT", ADMIN_UID))
  );
  await assertSucceeds(
    adminDb
      .doc("memberInvites/inv_acc_1")
      .set(makeMemberInvite(ADMIN_UID, ACCOUNTANT_EMAIL, "ACCOUNTANT"))
  );

  // Admin adds Staff by email + invite index
  await assertSucceeds(
    adminDb
      .doc(`users/${ADMIN_UID}/teamMembers/${STAFF_EMAIL}`)
      .set(makeTeamMember(ADMIN_UID, STAFF_EMAIL, "STAFF", ADMIN_UID))
  );
  await assertSucceeds(
    adminDb
      .doc("memberInvites/inv_staff_1")
      .set(makeMemberInvite(ADMIN_UID, STAFF_EMAIL, "STAFF"))
  );

  // Admin adds Viewer
  await assertSucceeds(
    adminDb
      .doc(`users/${ADMIN_UID}/teamMembers/${VIEWER_EMAIL}`)
      .set(makeTeamMember(ADMIN_UID, VIEWER_EMAIL, "VIEWER", ADMIN_UID))
  );

  // Accountant (verified email) can discover invite, read firm profile, and create client
  const accDb = testEnv.authenticatedContext(ACCOUNTANT_UID, {
    email: ACCOUNTANT_EMAIL,
    email_verified: true,
  }).firestore();
  await assertSucceeds(
    accDb.collection("memberInvites").where("memberKey", "==", ACCOUNTANT_EMAIL).get()
  );
  await assertSucceeds(accDb.doc(`users/${ADMIN_UID}/firmProfile/default`).get());
  await assertSucceeds(
    accDb.doc(`users/${ADMIN_UID}/clients/client_1`).set(makeClient(ADMIN_UID))
  );

  // Accountant CANNOT escalate own role or update firm settings
  await assertFails(
    accDb.doc(`users/${ADMIN_UID}/teamMembers/${ACCOUNTANT_EMAIL}`).update({
      role: "ADMIN",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    accDb.doc(`users/${ADMIN_UID}/firmProfile/default`).update({
      firmName: "Hijacked Firm",
      updatedAt: pastDate(500),
    })
  );

  // Email spoofing test: unverified email with Accountant's address MUST fail
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ACCOUNTANT_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(spoofDb.doc(`users/${ADMIN_UID}/firmProfile/default`).get());
  await assertFails(
    spoofDb.collection("memberInvites").where("memberKey", "==", ACCOUNTANT_EMAIL).get()
  );

  // Viewer can read clients/expenses, CANNOT create clients or expenses
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID, {
    email: VIEWER_EMAIL,
    email_verified: true,
  }).firestore();
  await assertSucceeds(viewerDb.collection(`users/${ADMIN_UID}/clients`).get());
  await assertFails(
    viewerDb.doc(`users/${ADMIN_UID}/clients/client_bad`).set(makeClient(ADMIN_UID))
  );
  await assertFails(
    viewerDb
      .doc(`users/${ADMIN_UID}/expenses/exp_viewer`)
      .set(makeExpense(ADMIN_UID, VIEWER_UID))
  );

  // Outsider is completely blocked
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID, {
    email: "stranger@other.com",
    email_verified: true,
  }).firestore();
  await assertFails(outsiderDb.collection(`users/${ADMIN_UID}/clients`).get());
  await assertFails(outsiderDb.collection("memberInvites").get());
});

test("Expense tracking & Admin-only approval workflow (Staff submit -> Admin approve)", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "balathegreat5599@gmail.com",
    email_verified: true,
  }).firestore();

  // Register Staff & Accountant via verified Google Email
  await assertSucceeds(
    adminDb
      .doc(`users/${ADMIN_UID}/teamMembers/${STAFF_EMAIL}`)
      .set(makeTeamMember(ADMIN_UID, STAFF_EMAIL, "STAFF", ADMIN_UID))
  );
  await assertSucceeds(
    adminDb
      .doc(`users/${ADMIN_UID}/teamMembers/${ACCOUNTANT_EMAIL}`)
      .set(makeTeamMember(ADMIN_UID, ACCOUNTANT_EMAIL, "ACCOUNTANT", ADMIN_UID))
  );

  // Staff submits PENDING expense
  const staffDb = testEnv.authenticatedContext(STAFF_UID, {
    email: STAFF_EMAIL,
    email_verified: true,
  }).firestore();
  const expRef = staffDb.doc(`users/${ADMIN_UID}/expenses/exp_1`);
  await assertSucceeds(expRef.set(makeExpense(ADMIN_UID, STAFF_UID)));

  // Staff CANNOT create an already-APPROVED expense
  await assertFails(
    staffDb
      .doc(`users/${ADMIN_UID}/expenses/exp_cheat`)
      .set(makeExpense(ADMIN_UID, STAFF_UID, pastDate(), { status: "APPROVED" }))
  );

  // Staff can edit own PENDING expense details
  await assertSucceeds(
    expRef.update({
      amountPaise: 275000,
      updatedAt: pastDate(1000),
    })
  );

  // Staff CANNOT self-approve
  await assertFails(
    expRef.update({
      status: "APPROVED",
      reviewedByUid: STAFF_UID,
      reviewedByName: "Staff",
      reviewedDate: "2026-12-10",
      approvalNotes: "Self approved",
      updatedAt: pastDate(800),
    })
  );

  // Accountant CANNOT approve expenses (Admin-only)
  const accDb = testEnv.authenticatedContext(ACCOUNTANT_UID, {
    email: ACCOUNTANT_EMAIL,
    email_verified: true,
  }).firestore();
  await assertFails(
    accDb.doc(`users/${ADMIN_UID}/expenses/exp_1`).update({
      status: "APPROVED",
      reviewedByUid: ACCOUNTANT_UID,
      reviewedByName: "Priya",
      reviewedDate: "2026-12-10",
      approvalNotes: "Looks fine",
      updatedAt: pastDate(700),
    })
  );

  // Admin approves the expense
  await assertSucceeds(
    adminDb.doc(`users/${ADMIN_UID}/expenses/exp_1`).update({
      status: "APPROVED",
      reviewedByUid: ADMIN_UID,
      reviewedByName: "Bala",
      reviewedDate: "2026-12-10",
      approvalNotes: "Verified challan receipt",
      updatedAt: pastDate(500),
    })
  );

  // Once APPROVED, Staff cannot edit or delete the expense
  await assertFails(
    expRef.update({
      amountPaise: 999900,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(expRef.delete());
});

test("Owner-private TOTP 2-Step Login OTP config cannot be read by teammates or outsiders", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "balathegreat5599@gmail.com",
    email_verified: true,
  }).firestore();

  const totpRef = adminDb.doc(`users/${ADMIN_UID}/security/totp`);
  await assertSucceeds(
    totpRef.set({
      userId: ADMIN_UID,
      totpEnabled: true,
      totpSecret: "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(totpRef.get());

  // Even an invited team member CANNOT read the owner's private TOTP secret
  await assertSucceeds(
    adminDb
      .doc(`users/${ADMIN_UID}/teamMembers/${ACCOUNTANT_EMAIL}`)
      .set(makeTeamMember(ADMIN_UID, ACCOUNTANT_EMAIL, "ADMIN", ADMIN_UID))
  );
  const teammateAdminDb = testEnv.authenticatedContext(ACCOUNTANT_UID, {
    email: ACCOUNTANT_EMAIL,
    email_verified: true,
  }).firestore();
  await assertFails(teammateAdminDb.doc(`users/${ADMIN_UID}/security/totp`).get());
  await assertFails(teammateAdminDb.collection(`users/${ADMIN_UID}/security`).get());
});

test("Super Admin balathegreat5599@gmail.com (verified) has full Admin access across workspaces; unverified spoof denied", async () => {
  const otherOwnerUid = "other_partner_555";
  const otherOwnerDb = testEnv.authenticatedContext(otherOwnerUid, {
    email: "other.partner@bsquare.in",
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    otherOwnerDb.doc(`users/${otherOwnerUid}/firmProfile/default`).set(makeFirmProfile(otherOwnerUid))
  );
  await assertSucceeds(
    otherOwnerDb.doc(`users/${otherOwnerUid}/expenses/exp_other_1`).set(makeExpense(otherOwnerUid, otherOwnerUid))
  );

  // Verified balathegreat5599@gmail.com gets full Admin access on any workspace
  const superAdminDb = testEnv.authenticatedContext("super_admin_uid_001", {
    email: "balathegreat5599@gmail.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(superAdminDb.doc(`users/${otherOwnerUid}/firmProfile/default`).get());
  await assertSucceeds(
    superAdminDb.doc(`users/${otherOwnerUid}/firmProfile/default`).update({
      upiId: "bsquare@okicici",
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    superAdminDb.doc(`users/${otherOwnerUid}/clients/client_sa_1`).set(makeClient(otherOwnerUid))
  );
  await assertSucceeds(
    superAdminDb.doc(`users/${otherOwnerUid}/expenses/exp_other_1`).update({
      status: "APPROVED",
      reviewedByUid: "super_admin_uid_001",
      reviewedByName: "Bala Super Admin",
      reviewedDate: "2026-12-10",
      approvalNotes: "Approved by Super Admin",
      updatedAt: pastDate(400),
    })
  );
  await assertSucceeds(superAdminDb.collection("memberInvites").get());

  // Unverified spoof with balathegreat5599@gmail.com MUST be denied
  const spoofSuperAdminDb = testEnv.authenticatedContext("spoof_sa_999", {
    email: "balathegreat5599@gmail.com",
    email_verified: false,
  }).firestore();
  await assertFails(spoofSuperAdminDb.doc(`users/${otherOwnerUid}/firmProfile/default`).get());
  await assertFails(spoofSuperAdminDb.doc(`users/${otherOwnerUid}/clients/client_sa_1`).get());
});

test("Invoice discountPaise is accepted when non-negative and rejected when negative", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "balathegreat5599@gmail.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    adminDb.doc(`users/${ADMIN_UID}/clients/client_disc_1`).set(makeClient(ADMIN_UID))
  );

  const ts = pastDate();
  const baseInvoice = {
    userId: ADMIN_UID,
    invoiceNumber: "BSA/26-27/001",
    invoiceType: "TAX_INVOICE",
    clientId: "client_disc_1",
    clientName: "Apex Precision Pvt Ltd",
    clientEmail: "accounts@apexprecision.in",
    clientGstin: "27AAACA5678K1Z2",
    clientPan: "AAACA5678K",
    clientAddress: "MIDC Andheri East, Mumbai",
    clientStateName: "Maharashtra",
    clientStateCode: "27",
    financialYear: "FY 2026-27",
    issueDate: "2026-12-10",
    dueDate: "2026-12-25",
    taxMode: "INTRA_STATE",
    items: [
      {
        description: "Monthly GST Return Filing",
        sacCode: "998232",
        period: "Nov 2026",
        quantity: 1,
        ratePaise: 500000,
        discountPaise: 50000,
        gstPercent: 18,
        taxablePaise: 450000,
        taxPaise: 81000,
        totalPaise: 531000,
      },
    ],
    discountPaise: 50000,
    subtotalPaise: 450000,
    cgstPaise: 40500,
    sgstPaise: 40500,
    igstPaise: 0,
    totalTaxPaise: 81000,
    grandTotalPaise: 531000,
    amountPaidPaise: 0,
    tdsDeductedPaise: 0,
    status: "ISSUED",
    notes: "Client loyalty discount applied",
    reminderEnabled: true,
    reminderIntervalDays: 3,
    initialEmailSentDate: "",
    lastReminderSentDate: "",
    reminderCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };

  const invRef = adminDb.doc(`users/${ADMIN_UID}/invoices/inv_disc_1`);
  await assertSucceeds(invRef.set(baseInvoice));

  // Updating discountPaise on an unpaid invoice succeeds
  await assertSucceeds(
    invRef.update({
      discountPaise: 100000,
      subtotalPaise: 400000,
      cgstPaise: 36000,
      sgstPaise: 36000,
      totalTaxPaise: 72000,
      grandTotalPaise: 472000,
      updatedAt: pastDate(500),
    })
  );

  // Negative discountPaise MUST fail
  await assertFails(
    adminDb.doc(`users/${ADMIN_UID}/invoices/inv_disc_bad`).set({
      ...baseInvoice,
      invoiceNumber: "BSA/26-27/002",
      discountPaise: -5000,
    })
  );
});


