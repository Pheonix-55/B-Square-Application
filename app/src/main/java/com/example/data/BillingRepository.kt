package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class BillingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in before accessing billing data.")
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun profileDoc(ownerId: String) = userDoc(ownerId).collection("firmProfile").document("default")
    private fun clientsCol(ownerId: String) = userDoc(ownerId).collection("clients")
    private fun invoicesCol(ownerId: String) = userDoc(ownerId).collection("invoices")
    private fun paymentsCol(ownerId: String) = userDoc(ownerId).collection("payments")
    private fun expensesCol(ownerId: String) = userDoc(ownerId).collection("expenses")
    private fun teamMembersCol(ownerId: String) = userDoc(ownerId).collection("teamMembers")
    private fun retainersCol(ownerId: String) = userDoc(ownerId).collection("recurringRetainers")
    private fun totpDoc(uid: String) = userDoc(uid).collection("security").document("totp")
    private fun memberInvitesCol() = db.collection("memberInvites")

    // --- Real-Time Observation Streams ---

    fun observeFirmProfile(workspaceOwnerId: String): Flow<FirmProfile> = flow {
        val path = "users/$workspaceOwnerId/firmProfile/default"
        emitAll(
            profileDoc(workspaceOwnerId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            FirmProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: FirmProfile(userId = workspaceOwnerId)
                    } else {
                        FirmProfile(
                            userId = workspaceOwnerId,
                            email = FirmProfile.SUPPORT_EMAIL,
                            partnerName = FirmProfile.DEFAULT_SIGNATORY_NAME
                        )
                    }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeClients(workspaceOwnerId: String): Flow<List<Client>> = flow {
        val path = "users/$workspaceOwnerId/clients"
        emitAll(
            clientsCol(workspaceOwnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Client::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.name.lowercase() }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeInvoices(workspaceOwnerId: String): Flow<List<Invoice>> = flow {
        val path = "users/$workspaceOwnerId/invoices"
        emitAll(
            invoicesCol(workspaceOwnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Invoice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<Invoice> { it.issueDate }
                            .thenByDescending { it.createdAt?.seconds ?: 0L }
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observePayments(workspaceOwnerId: String): Flow<List<PaymentRecord>> = flow {
        val path = "users/$workspaceOwnerId/payments"
        emitAll(
            paymentsCol(workspaceOwnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PaymentRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<PaymentRecord> { it.paymentDate }
                            .thenByDescending { it.createdAt?.seconds ?: 0L }
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeExpenses(workspaceOwnerId: String): Flow<List<Expense>> = flow {
        val path = "users/$workspaceOwnerId/expenses"
        emitAll(
            expensesCol(workspaceOwnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Expense::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<Expense> {
                            when (it.parsedStatus) {
                                ExpenseStatus.PENDING -> 0
                                ExpenseStatus.REJECTED -> 1
                                ExpenseStatus.APPROVED -> 2
                            }
                        }.thenByDescending { it.expenseDate }
                            .thenByDescending { it.createdAt?.seconds ?: 0L }
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeTeamMembers(workspaceOwnerId: String): Flow<List<TeamMember>> = flow {
        val path = "users/$workspaceOwnerId/teamMembers"
        emitAll(
            teamMembersCol(workspaceOwnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TeamMember::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<TeamMember> { !it.active }
                            .thenBy { it.parsedRole.ordinal }
                            .thenBy { it.displayName.lowercase() }
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeRecurringRetainers(workspaceOwnerId: String): Flow<List<RecurringRetainer>> = flow {
        val path = "users/$workspaceOwnerId/recurringRetainers"
        emitAll(
            retainersCol(workspaceOwnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RecurringRetainer::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<RecurringRetainer> { !it.active }
                            .thenBy { it.nextRunDate }
                            .thenBy { it.clientName.lowercase() }
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.LIST, path)
                    emit(emptyList())
                }
        )
    }

    fun observeMyInvites(email: String?, phone: String?): Flow<List<MemberInvite>> {
        val keys = buildList {
            val cleanEmail = email?.let { MemberIdentityUtils.normalizeEmail(it) }.orEmpty()
            if (cleanEmail.length >= 3 && MemberIdentityUtils.isValidMemberKey(cleanEmail)) {
                add(cleanEmail)
            }
            val cleanPhone = phone?.let { MemberIdentityUtils.normalizePhoneE164(it) }.orEmpty()
            if (cleanPhone.length >= 7 && MemberIdentityUtils.isValidMemberKey(cleanPhone)) {
                add(cleanPhone)
            }
        }.distinct()

        if (keys.isEmpty()) return flowOf(emptyList())

        val flows = keys.map { memberKey ->
            memberInvitesCol()
                .whereEqualTo("memberKey", memberKey)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        MemberInvite::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { it.active }
                }
                .catch { emit(emptyList()) }
        }

        return combine(flows) { lists ->
            lists.flatMap { it }
                .distinctBy { it.workspaceOwnerId }
                .sortedBy { it.firmName.lowercase() }
        }
    }

    fun observeUserSecurityConfig(userId: String): Flow<UserSecurityConfig> = flow {
        val path = "users/$userId/security/totp"
        emitAll(
            totpDoc(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserSecurityConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: UserSecurityConfig(userId = userId)
                    } else {
                        UserSecurityConfig(userId = userId, totpEnabled = false, totpSecret = "")
                    }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, OperationType.GET, path)
                    emit(UserSecurityConfig(userId = userId, totpEnabled = false, totpSecret = ""))
                }
        )
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        op: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser != null) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    // --- Firm Profile Mutations ---

    suspend fun ensureDefaultFirmProfile(workspaceOwnerId: String): Result<Unit> {
        var path = "users/$workspaceOwnerId/firmProfile/default"
        return try {
            val uid = requireUserId()
            // Only the personal workspace owner initializes their default profile
            if (uid != workspaceOwnerId) return Result.success(Unit)
            val ref = profileDoc(uid)
            path = ref.path
            val snap = ref.get().await()
            if (!snap.exists()) {
                val user = auth.currentUser
                val defaults = FirmProfile(
                    userId = uid,
                    firmName = "B Square and Associates",
                    subtitle = "Tax & Management Services",
                    partnerName = FirmProfile.DEFAULT_SIGNATORY_NAME,
                    email = FirmProfile.SUPPORT_EMAIL,
                    phone = user?.phoneNumber?.take(30).orEmpty(),
                    invoicePrefix = defaultPrefixForCurrentFy()
                )
                ref.set(buildFirmProfileCreateMap(uid, defaults)).await()
            } else {
                val updates = mutableMapOf<String, Any>()
                val existingSub = snap.getString("subtitle").orEmpty()
                if (existingSub.equals("Chartered Accountants", ignoreCase = true)) {
                    updates["subtitle"] = "Tax & Management Services"
                }
                val existingEmail = snap.getString("email").orEmpty().trim()
                if (existingEmail.isBlank() || MemberIdentityUtils.isSuperAdminEmail(existingEmail)) {
                    updates["email"] = FirmProfile.SUPPORT_EMAIL
                }
                val existingPartner = snap.getString("partnerName").orEmpty().trim()
                val authDisplayName = auth.currentUser?.displayName.orEmpty().trim()
                if (existingPartner.isBlank() ||
                    existingPartner.equals("Authorized Signatory", ignoreCase = true) ||
                    (authDisplayName.isNotBlank() && existingPartner.equals(authDisplayName, ignoreCase = true) && existingPartner != FirmProfile.DEFAULT_SIGNATORY_NAME)
                ) {
                    updates["partnerName"] = FirmProfile.DEFAULT_SIGNATORY_NAME
                }
                val existingGstin = snap.getString("gstin").orEmpty().trim()
                val existingGstEnabled = snap.getBoolean("gstEnabled") ?: false
                val existingGstPct = snap.getLong("defaultGstPercent") ?: 0L
                if (existingGstin.isEmpty() && existingGstEnabled && existingGstPct == 18L) {
                    updates["gstEnabled"] = false
                    updates["defaultGstPercent"] = 0L
                }
                if (updates.isNotEmpty()) {
                    updates["updatedAt"] = FieldValue.serverTimestamp()
                    ref.update(updates).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveFirmProfile(workspaceOwnerId: String, profile: FirmProfile): Result<Unit> {
        var path = "users/$workspaceOwnerId/firmProfile/default"
        return try {
            requireUserId()
            val cleanFirmName = profile.firmName.trim().take(120)
            require(cleanFirmName.isNotEmpty()) { "Firm name cannot be blank" }
            val cleanPrefix = profile.invoicePrefix.trim().take(30)
            require(cleanPrefix.isNotEmpty()) { "Invoice prefix cannot be blank" }

            val ref = profileDoc(workspaceOwnerId)
            path = ref.path
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "firmName" to cleanFirmName,
                        "subtitle" to profile.subtitle.trim().take(100),
                        "partnerName" to profile.partnerName.trim().take(100),
                        "membershipNo" to profile.membershipNo.trim().take(40),
                        "frn" to profile.frn.trim().take(40),
                        "gstin" to profile.gstin.trim().uppercase().take(20),
                        "pan" to profile.pan.trim().uppercase().take(20),
                        "address" to profile.address.trim().take(300),
                        "stateName" to profile.stateName.trim().take(60),
                        "stateCode" to profile.stateCode.trim().take(5),
                        "phone" to profile.phone.trim().take(30),
                        "email" to profile.email.trim().take(120),
                        "bankName" to profile.bankName.trim().take(100),
                        "accountNo" to profile.accountNo.trim().take(40),
                        "ifscCode" to profile.ifscCode.trim().uppercase().take(20),
                        "upiId" to profile.upiId.trim().take(100),
                        "invoicePrefix" to cleanPrefix,
                        "nextInvoiceNumber" to profile.nextInvoiceNumber.coerceIn(1L, 999999L),
                        "defaultGstPercent" to profile.defaultGstPercent.coerceIn(0L, 28L),
                        "defaultPaymentTerms" to profile.defaultPaymentTerms.trim().take(200),
                        "gstEnabled" to profile.gstEnabled,
                        "autoEmailOnIssue" to profile.autoEmailOnIssue,
                        "defaultReminderEnabled" to profile.defaultReminderEnabled,
                        "defaultReminderIntervalDays" to profile.defaultReminderIntervalDays.coerceIn(1L, 30L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    buildFirmProfileCreateMap(
                        workspaceOwnerId,
                        profile.copy(firmName = cleanFirmName, invoicePrefix = cleanPrefix)
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun buildFirmProfileCreateMap(ownerId: String, profile: FirmProfile): Map<String, Any> = mapOf(
        "userId" to ownerId,
        "firmName" to profile.firmName.trim().ifEmpty { "B Square and Associates" }.take(120),
        "subtitle" to profile.subtitle.trim().take(100),
        "partnerName" to profile.partnerName.trim().take(100),
        "membershipNo" to profile.membershipNo.trim().take(40),
        "frn" to profile.frn.trim().take(40),
        "gstin" to profile.gstin.trim().uppercase().take(20),
        "pan" to profile.pan.trim().uppercase().take(20),
        "address" to profile.address.trim().take(300),
        "stateName" to profile.stateName.trim().take(60),
        "stateCode" to profile.stateCode.trim().take(5),
        "phone" to profile.phone.trim().take(30),
        "email" to profile.email.trim().take(120),
        "bankName" to profile.bankName.trim().take(100),
        "accountNo" to profile.accountNo.trim().take(40),
        "ifscCode" to profile.ifscCode.trim().uppercase().take(20),
        "upiId" to profile.upiId.trim().take(100),
        "invoicePrefix" to profile.invoicePrefix.trim().ifEmpty { "BSA/26-27/" }.take(30),
        "nextInvoiceNumber" to profile.nextInvoiceNumber.coerceIn(1L, 999999L),
        "defaultGstPercent" to profile.defaultGstPercent.coerceIn(0L, 28L),
        "defaultPaymentTerms" to profile.defaultPaymentTerms.trim().take(200),
        "gstEnabled" to profile.gstEnabled,
        "autoEmailOnIssue" to profile.autoEmailOnIssue,
        "defaultReminderEnabled" to profile.defaultReminderEnabled,
        "defaultReminderIntervalDays" to profile.defaultReminderIntervalDays.coerceIn(1L, 30L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun defaultPrefixForCurrentFy(): String {
        val fy = DateUtils.currentFinancialYear().removePrefix("FY ")
        val parts = fy.split("-")
        return if (parts.size == 2 && parts[0].length == 4) {
            "BSA/${parts[0].takeLast(2)}-${parts[1]}/"
        } else {
            "BSA/26-27/"
        }
    }

    // --- Client CRUD ---

    suspend fun saveClient(workspaceOwnerId: String, client: Client): Result<String> {
        var path = "users/$workspaceOwnerId/clients"
        return try {
            requireUserId()
            val cleanName = client.name.trim().take(150)
            require(cleanName.isNotEmpty()) { "Client name is required" }
            val safeEntity = EntityType.fromRaw(client.entityType).name

            if (client.id.isBlank()) {
                val docRef = clientsCol(workspaceOwnerId).document()
                path = docRef.path
                val payload = mapOf(
                    "userId" to workspaceOwnerId,
                    "name" to cleanName,
                    "entityType" to safeEntity,
                    "contactPerson" to client.contactPerson.trim().take(100),
                    "phone" to client.phone.trim().take(30),
                    "email" to client.email.trim().take(120),
                    "address" to client.address.trim().take(300),
                    "gstin" to client.gstin.trim().uppercase().take(20),
                    "pan" to client.pan.trim().uppercase().take(20),
                    "stateName" to client.stateName.trim().take(60),
                    "stateCode" to client.stateCode.trim().take(5),
                    "notes" to client.notes.trim().take(400),
                    "active" to client.active,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = clientsCol(workspaceOwnerId).document(client.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "name" to cleanName,
                        "entityType" to safeEntity,
                        "contactPerson" to client.contactPerson.trim().take(100),
                        "phone" to client.phone.trim().take(30),
                        "email" to client.email.trim().take(120),
                        "address" to client.address.trim().take(300),
                        "gstin" to client.gstin.trim().uppercase().take(20),
                        "pan" to client.pan.trim().uppercase().take(20),
                        "stateName" to client.stateName.trim().take(60),
                        "stateCode" to client.stateCode.trim().take(5),
                        "notes" to client.notes.trim().take(400),
                        "active" to client.active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(client.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (client.id.isBlank()) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteClient(workspaceOwnerId: String, clientId: String): Result<Unit> {
        var path = "users/$workspaceOwnerId/clients/$clientId"
        return try {
            requireUserId()
            require(clientId.isNotBlank()) { "Client ID is required" }
            val docRef = clientsCol(workspaceOwnerId).document(clientId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Invoice Creation, Editing & Lifecycle ---

    suspend fun createInvoice(
        workspaceOwnerId: String,
        invoice: Invoice,
        currentProfile: FirmProfile,
        incrementSerial: Boolean
    ): Result<String> {
        var path = "users/$workspaceOwnerId/invoices"
        return try {
            requireUserId()
            val cleanNumber = invoice.invoiceNumber.trim().take(50)
            require(cleanNumber.isNotEmpty()) { "Invoice number is required" }
            require(invoice.clientId.isNotBlank()) { "Please select a client" }
            require(invoice.items.isNotEmpty() && invoice.items.size <= 25) {
                "Invoice must have between 1 and 25 service line items"
            }
            require(invoice.reimbursements.size <= 20) {
                "Maximum 20 reimbursement items allowed per invoice"
            }
            val safeStatus = if (invoice.parsedStatus == InvoiceStatus.DRAFT) {
                InvoiceStatus.DRAFT.name
            } else {
                InvoiceStatus.ISSUED.name
            }

            val invoiceRef = invoicesCol(workspaceOwnerId).document()
            path = invoiceRef.path

            val safeReimbursements = invoice.reimbursements
                .filter { it.description.isNotBlank() && it.amountPaise > 0L }
                .take(20)
            val safeReimbPaise = if (safeReimbursements.isNotEmpty()) {
                safeReimbursements.sumOf { it.amountPaise.coerceAtLeast(0L) }
            } else {
                invoice.reimbursementPaise.coerceAtLeast(0L)
            }

            val payload = mapOf(
                "userId" to workspaceOwnerId,
                "invoiceNumber" to cleanNumber,
                "invoiceType" to invoice.parsedType.name,
                "clientId" to invoice.clientId.trim(),
                "clientName" to invoice.clientName.trim().take(150),
                "clientEmail" to invoice.clientEmail.trim().take(120),
                "clientGstin" to invoice.clientGstin.trim().uppercase().take(20),
                "clientPan" to invoice.clientPan.trim().uppercase().take(20),
                "clientAddress" to invoice.clientAddress.trim().take(300),
                "clientStateName" to invoice.clientStateName.trim().take(60),
                "clientStateCode" to invoice.clientStateCode.trim().take(5),
                "financialYear" to invoice.financialYear.trim().take(30),
                "issueDate" to invoice.issueDate.trim().take(10),
                "dueDate" to invoice.dueDate.trim().take(10),
                "taxMode" to invoice.parsedTaxMode.name,
                "items" to invoice.items.map { it.toMap() },
                "discountPaise" to invoice.discountPaise.coerceAtLeast(0L),
                "reimbursements" to safeReimbursements.map { it.toMap() },
                "reimbursementPaise" to safeReimbPaise,
                "subtotalPaise" to invoice.subtotalPaise.coerceAtLeast(0L),
                "cgstPaise" to invoice.cgstPaise.coerceAtLeast(0L),
                "sgstPaise" to invoice.sgstPaise.coerceAtLeast(0L),
                "igstPaise" to invoice.igstPaise.coerceAtLeast(0L),
                "totalTaxPaise" to invoice.totalTaxPaise.coerceAtLeast(0L),
                "grandTotalPaise" to invoice.grandTotalPaise.coerceAtLeast(0L),
                "amountPaidPaise" to 0L,
                "tdsDeductedPaise" to 0L,
                "status" to safeStatus,
                "notes" to invoice.notes.trim().take(500),
                "reminderEnabled" to invoice.reminderEnabled,
                "reminderIntervalDays" to invoice.reminderIntervalDays.coerceIn(1L, 30L),
                "initialEmailSentDate" to "",
                "lastReminderSentDate" to "",
                "reminderCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val batch = db.batch()
            batch.set(invoiceRef, payload)

            if (incrementSerial) {
                val profRef = profileDoc(workspaceOwnerId)
                val profSnap = profRef.get().await()
                val nextNum = (currentProfile.nextInvoiceNumber + 1L).coerceIn(1L, 999999L)
                if (profSnap.exists()) {
                    batch.update(
                        profRef,
                        mapOf(
                            "nextInvoiceNumber" to nextNum,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else if (auth.currentUser?.uid == workspaceOwnerId) {
                    batch.set(
                        profRef,
                        buildFirmProfileCreateMap(workspaceOwnerId, currentProfile.copy(nextInvoiceNumber = nextNum))
                    )
                }
            }

            batch.commit().await()
            Result.success(invoiceRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUnpaidInvoice(workspaceOwnerId: String, invoice: Invoice): Result<Unit> {
        var path = "users/$workspaceOwnerId/invoices/${invoice.id}"
        return try {
            requireUserId()
            require(invoice.id.isNotBlank()) { "Invoice ID is required" }
            require(invoice.canEdit) { "Only unpaid Draft or Issued invoices can be edited" }
            require(invoice.items.isNotEmpty() && invoice.items.size <= 25) {
                "Invoice must have between 1 and 25 service line items"
            }

            require(invoice.reimbursements.size <= 20) {
                "Maximum 20 reimbursement items allowed per invoice"
            }

            val docRef = invoicesCol(workspaceOwnerId).document(invoice.id)
            path = docRef.path
            val safeStatus = if (invoice.parsedStatus == InvoiceStatus.DRAFT) {
                InvoiceStatus.DRAFT.name
            } else {
                InvoiceStatus.ISSUED.name
            }
            val safeReimbursements = invoice.reimbursements
                .filter { it.description.isNotBlank() && it.amountPaise > 0L }
                .take(20)
            val safeReimbPaise = if (safeReimbursements.isNotEmpty()) {
                safeReimbursements.sumOf { it.amountPaise.coerceAtLeast(0L) }
            } else {
                invoice.reimbursementPaise.coerceAtLeast(0L)
            }

            docRef.update(
                mapOf(
                    "invoiceNumber" to invoice.invoiceNumber.trim().take(50),
                    "invoiceType" to invoice.parsedType.name,
                    "clientId" to invoice.clientId.trim(),
                    "clientName" to invoice.clientName.trim().take(150),
                    "clientEmail" to invoice.clientEmail.trim().take(120),
                    "clientGstin" to invoice.clientGstin.trim().uppercase().take(20),
                    "clientPan" to invoice.clientPan.trim().uppercase().take(20),
                    "clientAddress" to invoice.clientAddress.trim().take(300),
                    "clientStateName" to invoice.clientStateName.trim().take(60),
                    "clientStateCode" to invoice.clientStateCode.trim().take(5),
                    "financialYear" to invoice.financialYear.trim().take(30),
                    "issueDate" to invoice.issueDate.trim().take(10),
                    "dueDate" to invoice.dueDate.trim().take(10),
                    "taxMode" to invoice.parsedTaxMode.name,
                    "items" to invoice.items.map { it.toMap() },
                    "discountPaise" to invoice.discountPaise.coerceAtLeast(0L),
                    "reimbursements" to safeReimbursements.map { it.toMap() },
                    "reimbursementPaise" to safeReimbPaise,
                    "subtotalPaise" to invoice.subtotalPaise.coerceAtLeast(0L),
                    "cgstPaise" to invoice.cgstPaise.coerceAtLeast(0L),
                    "sgstPaise" to invoice.sgstPaise.coerceAtLeast(0L),
                    "igstPaise" to invoice.igstPaise.coerceAtLeast(0L),
                    "totalTaxPaise" to invoice.totalTaxPaise.coerceAtLeast(0L),
                    "grandTotalPaise" to invoice.grandTotalPaise.coerceAtLeast(0L),
                    "status" to safeStatus,
                    "notes" to invoice.notes.trim().take(500),
                    "reminderEnabled" to invoice.reminderEnabled,
                    "reminderIntervalDays" to invoice.reminderIntervalDays.coerceIn(1L, 30L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun issueDraftInvoice(workspaceOwnerId: String, invoiceId: String): Result<Unit> {
        var path = "users/$workspaceOwnerId/invoices/$invoiceId"
        return try {
            requireUserId()
            val docRef = invoicesCol(workspaceOwnerId).document(invoiceId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "status" to InvoiceStatus.ISSUED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelInvoice(workspaceOwnerId: String, invoiceId: String): Result<Unit> {
        var path = "users/$workspaceOwnerId/invoices/$invoiceId"
        return try {
            requireUserId()
            val docRef = invoicesCol(workspaceOwnerId).document(invoiceId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "status" to InvoiceStatus.CANCELLED.name,
                    "reminderEnabled" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteInvoice(workspaceOwnerId: String, invoiceId: String): Result<Unit> {
        var path = "users/$workspaceOwnerId/invoices/$invoiceId"
        return try {
            requireUserId()
            val docRef = invoicesCol(workspaceOwnerId).document(invoiceId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Atomic Payment & Section 194J TDS Recording ---

    suspend fun recordPayment(
        workspaceOwnerId: String,
        invoice: Invoice,
        amountReceivedPaise: Long,
        tdsDeductedPaise: Long,
        paymentMode: PaymentMode,
        referenceNo: String,
        paymentDate: String,
        notes: String
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/payments"
        return try {
            requireUserId()
            require(invoice.id.isNotBlank()) { "Invoice ID is required" }
            require(invoice.canRecordPayment) { "Invoice is not open for payment" }
            require(amountReceivedPaise >= 0L && tdsDeductedPaise >= 0L) { "Amounts must be non-negative" }
            val incomingTotal = amountReceivedPaise + tdsDeductedPaise
            require(incomingTotal > 0L) { "Enter a cash amount or TDS deduction greater than zero" }
            require(incomingTotal <= invoice.balanceDuePaise) {
                "Payment + TDS exceeds balance due (${CurrencyFormatter.formatInr(invoice.balanceDuePaise)})"
            }

            val newAmountPaid = invoice.amountPaidPaise + amountReceivedPaise
            val newTdsDeducted = invoice.tdsDeductedPaise + tdsDeductedPaise
            val newTotalSettled = newAmountPaid + newTdsDeducted
            val newStatus = if (newTotalSettled >= invoice.grandTotalPaise) {
                InvoiceStatus.PAID.name
            } else {
                InvoiceStatus.PARTIALLY_PAID.name
            }

            val paymentRef = paymentsCol(workspaceOwnerId).document()
            val invoiceRef = invoicesCol(workspaceOwnerId).document(invoice.id)
            path = paymentRef.path

            val paymentPayload = mapOf(
                "userId" to workspaceOwnerId,
                "invoiceId" to invoice.id,
                "invoiceNumber" to invoice.invoiceNumber.trim().take(50),
                "clientId" to invoice.clientId,
                "clientName" to invoice.clientName.trim().take(150),
                "amountReceivedPaise" to amountReceivedPaise,
                "tdsDeductedPaise" to tdsDeductedPaise,
                "paymentMode" to paymentMode.name,
                "referenceNo" to referenceNo.trim().take(80),
                "paymentDate" to paymentDate.trim().take(10),
                "notes" to notes.trim().take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val invoiceUpdate = mutableMapOf<String, Any>(
                "amountPaidPaise" to newAmountPaid,
                "tdsDeductedPaise" to newTdsDeducted,
                "status" to newStatus,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newStatus == InvoiceStatus.PAID.name) {
                invoiceUpdate["reminderEnabled"] = false
            }

            val batch = db.batch()
            batch.set(paymentRef, paymentPayload)
            batch.update(invoiceRef, invoiceUpdate)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun undoPayment(
        workspaceOwnerId: String,
        invoice: Invoice,
        payment: PaymentRecord
    ): Result<InvoiceStatus> {
        var path = "users/$workspaceOwnerId/payments/${payment.id}"
        return try {
            requireUserId()
            require(invoice.id.isNotBlank()) { "Invoice ID is required" }
            require(payment.id.isNotBlank()) { "Payment receipt ID is required" }
            require(invoice.canUndoPayment) { "No recorded payment available to undo on this invoice" }

            val oldTotalSettled = invoice.amountPaidPaise + invoice.tdsDeductedPaise
            val newAmountPaid = (invoice.amountPaidPaise - payment.amountReceivedPaise.coerceAtLeast(0L)).coerceAtLeast(0L)
            val newTdsDeducted = (invoice.tdsDeductedPaise - payment.tdsDeductedPaise.coerceAtLeast(0L)).coerceAtLeast(0L)
            val newTotalSettled = newAmountPaid + newTdsDeducted
            require(newTotalSettled < oldTotalSettled) { "Nothing changed when reversing this payment receipt" }

            val newStatus = if (newTotalSettled == 0L) {
                InvoiceStatus.ISSUED
            } else {
                InvoiceStatus.PARTIALLY_PAID
            }

            val paymentRef = paymentsCol(workspaceOwnerId).document(payment.id)
            val invoiceRef = invoicesCol(workspaceOwnerId).document(invoice.id)
            path = paymentRef.path

            val invoiceUpdate = mutableMapOf<String, Any>(
                "amountPaidPaise" to newAmountPaid,
                "tdsDeductedPaise" to newTdsDeducted,
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (invoice.parsedStatus == InvoiceStatus.PAID) {
                invoiceUpdate["reminderEnabled"] = true
            }

            val batch = db.batch()
            batch.delete(paymentRef)
            batch.update(invoiceRef, invoiceUpdate)
            batch.commit().await()
            Result.success(newStatus)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun resetInvoiceToUnpaid(
        workspaceOwnerId: String,
        invoice: Invoice,
        payments: List<PaymentRecord>
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/invoices/${invoice.id}"
        return try {
            requireUserId()
            require(invoice.id.isNotBlank()) { "Invoice ID is required" }
            require(invoice.canUndoPayment) { "Invoice is already unpaid or cancelled" }

            val invoiceRef = invoicesCol(workspaceOwnerId).document(invoice.id)
            val batch = db.batch()
            payments.filter { it.id.isNotBlank() }.forEach { pay ->
                batch.delete(paymentsCol(workspaceOwnerId).document(pay.id))
            }
            batch.update(
                invoiceRef,
                mapOf(
                    "amountPaidPaise" to 0L,
                    "tdsDeductedPaise" to 0L,
                    "status" to InvoiceStatus.ISSUED.name,
                    "reminderEnabled" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Email Dispatch & Payment Reminder Tracking ---

    suspend fun recordInitialEmailSent(
        workspaceOwnerId: String,
        invoice: Invoice,
        recipientEmail: String,
        sentDateIso: String = DateUtils.todayIso()
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/invoices/${invoice.id}"
        return try {
            requireUserId()
            if (invoice.id.isBlank() ||
                invoice.parsedStatus == InvoiceStatus.PAID ||
                invoice.parsedStatus == InvoiceStatus.CANCELLED
            ) {
                return Result.success(Unit)
            }
            val docRef = invoicesCol(workspaceOwnerId).document(invoice.id)
            path = docRef.path
            docRef.update(
                mapOf(
                    "clientEmail" to recipientEmail.trim().take(120),
                    "initialEmailSentDate" to sentDateIso.trim().take(10),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordPaymentReminderSent(
        workspaceOwnerId: String,
        invoice: Invoice,
        recipientEmail: String,
        sentDateIso: String = DateUtils.todayIso()
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/invoices/${invoice.id}"
        return try {
            requireUserId()
            if (invoice.id.isBlank() ||
                invoice.parsedStatus == InvoiceStatus.PAID ||
                invoice.parsedStatus == InvoiceStatus.CANCELLED
            ) {
                return Result.success(Unit)
            }
            val docRef = invoicesCol(workspaceOwnerId).document(invoice.id)
            path = docRef.path
            docRef.update(
                mapOf(
                    "clientEmail" to recipientEmail.trim().take(120),
                    "lastReminderSentDate" to sentDateIso.trim().take(10),
                    "reminderCount" to (invoice.reminderCount + 1L).coerceIn(0L, 1000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateInvoiceReminderSettings(
        workspaceOwnerId: String,
        invoice: Invoice,
        enabled: Boolean,
        intervalDays: Long
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/invoices/${invoice.id}"
        return try {
            requireUserId()
            require(invoice.id.isNotBlank()) { "Invoice ID is required" }
            require(
                invoice.parsedStatus != InvoiceStatus.PAID &&
                    invoice.parsedStatus != InvoiceStatus.CANCELLED
            ) { "Reminders cannot be changed on Paid or Cancelled invoices" }

            val docRef = invoicesCol(workspaceOwnerId).document(invoice.id)
            path = docRef.path
            docRef.update(
                mapOf(
                    "reminderEnabled" to enabled,
                    "reminderIntervalDays" to intervalDays.coerceIn(1L, 30L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Expense Tracking & Admin Approval Workflow ---

    suspend fun saveExpense(
        workspaceOwnerId: String,
        expense: Expense,
        submitterName: String,
        submitterContact: String
    ): Result<String> {
        var path = "users/$workspaceOwnerId/expenses"
        return try {
            val currentUid = requireUserId()
            val cleanTitle = expense.title.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "Expense title is required" }
            require(expense.amountPaise > 0L) { "Expense amount must be greater than zero" }
            val safeGst = expense.gstPaise.coerceIn(0L, expense.amountPaise)
            val safeCategory = ExpenseCategory.fromRaw(expense.category).name
            val safeMode = PaymentMode.fromRaw(expense.paymentMode).name
            val safeDate = expense.expenseDate.trim().take(10).ifEmpty { DateUtils.todayIso() }

            if (expense.id.isBlank()) {
                val docRef = expensesCol(workspaceOwnerId).document()
                path = docRef.path
                val payload = mapOf(
                    "userId" to workspaceOwnerId,
                    "title" to cleanTitle,
                    "category" to safeCategory,
                    "vendorName" to expense.vendorName.trim().take(120),
                    "clientId" to expense.clientId.trim().take(128),
                    "clientName" to expense.clientName.trim().take(150),
                    "amountPaise" to expense.amountPaise,
                    "gstPaise" to safeGst,
                    "expenseDate" to safeDate,
                    "paymentMode" to safeMode,
                    "referenceNo" to expense.referenceNo.trim().take(80),
                    "notes" to expense.notes.trim().take(400),
                    "status" to ExpenseStatus.PENDING.name,
                    "submittedByUid" to currentUid,
                    "submittedByName" to submitterName.trim().ifEmpty { "Team Member" }.take(100),
                    "submittedByEmail" to submitterContact.trim().take(120),
                    "reviewedByUid" to "",
                    "reviewedByName" to "",
                    "reviewedDate" to "",
                    "approvalNotes" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = expensesCol(workspaceOwnerId).document(expense.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "title" to cleanTitle,
                        "category" to safeCategory,
                        "vendorName" to expense.vendorName.trim().take(120),
                        "clientId" to expense.clientId.trim().take(128),
                        "clientName" to expense.clientName.trim().take(150),
                        "amountPaise" to expense.amountPaise,
                        "gstPaise" to safeGst,
                        "expenseDate" to safeDate,
                        "paymentMode" to safeMode,
                        "referenceNo" to expense.referenceNo.trim().take(80),
                        "notes" to expense.notes.trim().take(400),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(expense.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (expense.id.isBlank()) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun reviewExpense(
        workspaceOwnerId: String,
        expenseId: String,
        approve: Boolean,
        reviewerName: String,
        approvalNotes: String
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/expenses/$expenseId"
        return try {
            val reviewerUid = requireUserId()
            require(expenseId.isNotBlank()) { "Expense ID is required" }
            val docRef = expensesCol(workspaceOwnerId).document(expenseId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "status" to if (approve) ExpenseStatus.APPROVED.name else ExpenseStatus.REJECTED.name,
                    "reviewedByUid" to reviewerUid,
                    "reviewedByName" to reviewerName.trim().ifEmpty { "Admin" }.take(100),
                    "reviewedDate" to DateUtils.todayIso(),
                    "approvalNotes" to approvalNotes.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun reopenRejectedExpense(
        workspaceOwnerId: String,
        expenseId: String
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/expenses/$expenseId"
        return try {
            requireUserId()
            require(expenseId.isNotBlank()) { "Expense ID is required" }
            val docRef = expensesCol(workspaceOwnerId).document(expenseId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "status" to ExpenseStatus.PENDING.name,
                    "reviewedByUid" to "",
                    "reviewedByName" to "",
                    "reviewedDate" to "",
                    "approvalNotes" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(workspaceOwnerId: String, expenseId: String): Result<Unit> {
        var path = "users/$workspaceOwnerId/expenses/$expenseId"
        return try {
            requireUserId()
            require(expenseId.isNotBlank()) { "Expense ID is required" }
            val docRef = expensesCol(workspaceOwnerId).document(expenseId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Multi-User Team & Role Access Control (Admin Only) ---

    suspend fun saveTeamMember(
        workspaceOwnerId: String,
        firmName: String,
        displayName: String,
        email: String,
        phone: String,
        role: UserRole,
        active: Boolean,
        existingMemberKey: String? = null
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/teamMembers"
        return try {
            val adminUid = requireUserId()
            val cleanName = displayName.trim().take(100)
            require(cleanName.isNotEmpty()) { "Team member name is required" }

            val cleanEmail = MemberIdentityUtils.normalizeEmail(email).take(120)
            val cleanPhone = MemberIdentityUtils.normalizePhoneE164(phone).take(30)
            require(cleanEmail.length >= 3 || cleanPhone.length >= 7) {
                "Enter a valid Google email or mobile number for OTP login"
            }

            val memberKey = existingMemberKey?.takeIf { it.isNotBlank() }
                ?: cleanEmail.ifBlank { cleanPhone }
            require(MemberIdentityUtils.isValidMemberKey(memberKey)) {
                "Invalid login identifier format"
            }

            val memberRef = teamMembersCol(workspaceOwnerId).document(memberKey)
            val inviteDocId = MemberIdentityUtils.buildInviteDocId(workspaceOwnerId, memberKey)
            val inviteRef = memberInvitesCol().document(inviteDocId)
            path = memberRef.path

            val safeFirmName = firmName.trim().ifEmpty { "B Square and Associates" }.take(120)
            val existingSnap = memberRef.get().await()
            val existingInviteSnap = inviteRef.get().await()

            val batch = db.batch()
            if (existingSnap.exists()) {
                batch.update(
                    memberRef,
                    mapOf(
                        "displayName" to cleanName,
                        "email" to cleanEmail,
                        "phone" to cleanPhone,
                        "role" to role.name,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    memberRef,
                    mapOf(
                        "workspaceOwnerId" to workspaceOwnerId,
                        "memberKey" to memberKey,
                        "displayName" to cleanName,
                        "email" to cleanEmail,
                        "phone" to cleanPhone,
                        "role" to role.name,
                        "active" to active,
                        "addedByUid" to adminUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (existingInviteSnap.exists()) {
                batch.update(
                    inviteRef,
                    mapOf(
                        "firmName" to safeFirmName,
                        "displayName" to cleanName,
                        "role" to role.name,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    inviteRef,
                    mapOf(
                        "workspaceOwnerId" to workspaceOwnerId,
                        "memberKey" to memberKey,
                        "firmName" to safeFirmName,
                        "displayName" to cleanName,
                        "role" to role.name,
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeTeamMember(
        workspaceOwnerId: String,
        memberKey: String
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/teamMembers/$memberKey"
        return try {
            requireUserId()
            require(MemberIdentityUtils.isValidMemberKey(memberKey)) { "Invalid team member key" }
            val memberRef = teamMembersCol(workspaceOwnerId).document(memberKey)
            val inviteRef = memberInvitesCol().document(
                MemberIdentityUtils.buildInviteDocId(workspaceOwnerId, memberKey)
            )
            path = memberRef.path

            val batch = db.batch()
            batch.delete(memberRef)
            batch.delete(inviteRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Owner-Private 2-Step TOTP Authenticator Config ---

    suspend fun saveTotpConfig(enabled: Boolean, secret: String): Result<Unit> {
        var path = "users/unknown/security/totp"
        return try {
            val uid = requireUserId()
            val ref = totpDoc(uid)
            path = ref.path
            val cleanSecret = if (enabled) secret.trim().uppercase().take(128) else ""
            if (enabled) {
                require(cleanSecret.length >= 16) { "Invalid authenticator key" }
            }
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "totpEnabled" to enabled,
                        "totpSecret" to cleanSecret,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "totpEnabled" to enabled,
                        "totpSecret" to cleanSecret,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Recurring Retainer Invoices ---

    suspend fun saveRecurringRetainer(
        workspaceOwnerId: String,
        retainer: RecurringRetainer
    ): Result<String> {
        var path = "users/$workspaceOwnerId/recurringRetainers"
        return try {
            requireUserId()
            val cleanTitle = retainer.title.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "Retainer title is required" }
            require(retainer.clientId.isNotBlank()) { "Select a client for this retainer" }
            require(retainer.items.isNotEmpty() && retainer.items.size <= 15) {
                "Retainer must include at least 1 service item"
            }
            val safeSubtotal = retainer.items.sumOf { it.taxablePaise.coerceAtLeast(0L) }
                .takeIf { it > 0L } ?: retainer.subtotalPaise
            require(safeSubtotal > 0L) { "Retainer fee must be greater than zero" }
            val safeNextDate = retainer.nextRunDate.trim().take(10).takeIf { DateUtils.isValidIsoDate(it) }
                ?: DateUtils.todayIso()
            val safeFreq = retainer.parsedFrequency.name
            val safeDueDays = retainer.dueDays.coerceIn(0L, 90L)

            if (retainer.id.isBlank()) {
                val docRef = retainersCol(workspaceOwnerId).document()
                path = docRef.path
                val payload = mapOf(
                    "userId" to workspaceOwnerId,
                    "title" to cleanTitle,
                    "clientId" to retainer.clientId.trim(),
                    "clientName" to retainer.clientName.trim().take(150),
                    "clientEmail" to retainer.clientEmail.trim().take(120),
                    "frequency" to safeFreq,
                    "nextRunDate" to safeNextDate,
                    "lastGeneratedDate" to "",
                    "dueDays" to safeDueDays,
                    "items" to retainer.items.map { it.toMap() },
                    "subtotalPaise" to safeSubtotal,
                    "notes" to retainer.notes.trim().take(500),
                    "active" to retainer.active,
                    "generatedCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = retainersCol(workspaceOwnerId).document(retainer.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "title" to cleanTitle,
                        "clientId" to retainer.clientId.trim(),
                        "clientName" to retainer.clientName.trim().take(150),
                        "clientEmail" to retainer.clientEmail.trim().take(120),
                        "frequency" to safeFreq,
                        "nextRunDate" to safeNextDate,
                        "dueDays" to safeDueDays,
                        "items" to retainer.items.map { it.toMap() },
                        "subtotalPaise" to safeSubtotal,
                        "notes" to retainer.notes.trim().take(500),
                        "active" to retainer.active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(retainer.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (retainer.id.isBlank()) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleRetainerActive(
        workspaceOwnerId: String,
        retainerId: String,
        active: Boolean
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/recurringRetainers/$retainerId"
        return try {
            requireUserId()
            val docRef = retainersCol(workspaceOwnerId).document(retainerId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRecurringRetainer(
        workspaceOwnerId: String,
        retainerId: String
    ): Result<Unit> {
        var path = "users/$workspaceOwnerId/recurringRetainers/$retainerId"
        return try {
            requireUserId()
            val docRef = retainersCol(workspaceOwnerId).document(retainerId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun generateInvoiceFromRetainer(
        workspaceOwnerId: String,
        retainer: RecurringRetainer,
        client: Client,
        fallbackProfile: FirmProfile,
        issueImmediately: Boolean = false
    ): Result<Pair<String, String>> {
        var path = "users/$workspaceOwnerId/invoices"
        return try {
            requireUserId()
            require(retainer.id.isNotBlank()) { "Retainer ID is required" }
            require(retainer.items.isNotEmpty()) { "Retainer has no billable items" }

            val profRef = profileDoc(workspaceOwnerId)
            val profSnap = profRef.get().await()
            val liveProfile = if (profSnap.exists()) {
                profSnap.toObject(FirmProfile::class.java) ?: fallbackProfile
            } else {
                fallbackProfile
            }

            val invoiceNumber = liveProfile.formatNextInvoiceNumber()
            val nextSerial = (liveProfile.nextInvoiceNumber + 1L).coerceIn(1L, 999999L)
            val issueDate = DateUtils.todayIso()
            val dueDate = DateUtils.addDaysToIso(issueDate, retainer.dueDays.toInt().coerceIn(0, 90))
            val fy = DateUtils.currentFinancialYear()
            val cycleLabel = DateUtils.formatMonthYear(retainer.nextRunDate).ifBlank { fy }

            val applyGst = liveProfile.gstEnabled
            val taxMode = when {
                !applyGst -> TaxMode.NON_GST
                client.stateCode.isNotBlank() &&
                    liveProfile.stateCode.isNotBlank() &&
                    client.stateCode != liveProfile.stateCode -> TaxMode.INTER_STATE
                else -> TaxMode.INTRA_STATE
            }
            val invoiceType = if (applyGst) InvoiceType.TAX_INVOICE else InvoiceType.BILL_OF_SUPPLY

            val computedItems = retainer.items.map { item ->
                val resolvedPeriod = item.period.ifBlank {
                    when (retainer.parsedFrequency) {
                        RetainerFrequency.MONTHLY -> cycleLabel
                        RetainerFrequency.QUARTERLY -> "Quarter ($cycleLabel)"
                        RetainerFrequency.HALF_YEARLY -> "Half-Year ($cycleLabel)"
                        RetainerFrequency.YEARLY -> fy
                    }
                }
                InvoiceLineItem.compute(
                    description = item.description.ifBlank { retainer.title },
                    sacCode = item.sacCode.ifBlank { "998222" },
                    period = resolvedPeriod,
                    quantity = item.quantity,
                    ratePaise = item.ratePaise,
                    gstPercent = if (applyGst) {
                        item.gstPercent.takeIf { it > 0L } ?: liveProfile.defaultGstPercent
                    } else 0L,
                    applyGst = applyGst,
                    discountPaise = item.discountPaise
                )
            }

            val discountPaise = computedItems.sumOf { it.discountPaise }
            val subtotalPaise = computedItems.sumOf { it.taxablePaise }
            val totalTaxPaise = computedItems.sumOf { it.taxPaise }
            val cgstPaise = if (taxMode == TaxMode.INTRA_STATE) totalTaxPaise / 2L else 0L
            val sgstPaise = if (taxMode == TaxMode.INTRA_STATE) totalTaxPaise - cgstPaise else 0L
            val igstPaise = if (taxMode == TaxMode.INTER_STATE) totalTaxPaise else 0L
            val grandTotalPaise = subtotalPaise + totalTaxPaise

            val invoiceRef = invoicesCol(workspaceOwnerId).document()
            val retainerRef = retainersCol(workspaceOwnerId).document(retainer.id)
            path = invoiceRef.path

            val invoicePayload = mapOf(
                "userId" to workspaceOwnerId,
                "invoiceNumber" to invoiceNumber,
                "invoiceType" to invoiceType.name,
                "clientId" to client.id,
                "clientName" to client.name.trim().take(150),
                "clientEmail" to client.email.trim().ifBlank { retainer.clientEmail.trim() }.take(120),
                "clientGstin" to client.gstin.trim().uppercase().take(20),
                "clientPan" to client.pan.trim().uppercase().take(20),
                "clientAddress" to client.address.trim().take(300),
                "clientStateName" to client.stateName.trim().take(60),
                "clientStateCode" to client.stateCode.trim().take(5),
                "financialYear" to fy,
                "issueDate" to issueDate,
                "dueDate" to dueDate,
                "taxMode" to taxMode.name,
                "items" to computedItems.map { it.toMap() },
                "discountPaise" to discountPaise,
                "reimbursements" to emptyList<Map<String, Any>>(),
                "reimbursementPaise" to 0L,
                "subtotalPaise" to subtotalPaise,
                "cgstPaise" to cgstPaise,
                "sgstPaise" to sgstPaise,
                "igstPaise" to igstPaise,
                "totalTaxPaise" to totalTaxPaise,
                "grandTotalPaise" to grandTotalPaise,
                "amountPaidPaise" to 0L,
                "tdsDeductedPaise" to 0L,
                "status" to if (issueImmediately) InvoiceStatus.ISSUED.name else InvoiceStatus.DRAFT.name,
                "notes" to retainer.notes.ifBlank { liveProfile.defaultPaymentTerms }.trim().take(500),
                "reminderEnabled" to liveProfile.defaultReminderEnabled,
                "reminderIntervalDays" to liveProfile.defaultReminderIntervalDays.coerceIn(1L, 30L),
                "initialEmailSentDate" to "",
                "lastReminderSentDate" to "",
                "reminderCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val nextScheduledDate = DateUtils.addMonthsToIso(
                retainer.nextRunDate,
                retainer.parsedFrequency.monthsInterval
            )

            val batch = db.batch()
            batch.set(invoiceRef, invoicePayload)
            if (profSnap.exists()) {
                batch.update(
                    profRef,
                    mapOf(
                        "nextInvoiceNumber" to nextSerial,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else if (auth.currentUser?.uid == workspaceOwnerId) {
                batch.set(
                    profRef,
                    buildFirmProfileCreateMap(workspaceOwnerId, liveProfile.copy(nextInvoiceNumber = nextSerial))
                )
            }
            batch.update(
                retainerRef,
                mapOf(
                    "nextRunDate" to nextScheduledDate,
                    "lastGeneratedDate" to issueDate,
                    "generatedCount" to (retainer.generatedCount + 1L).coerceAtMost(10000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(invoiceRef.id to invoiceNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
