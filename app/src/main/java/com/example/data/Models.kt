package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToLong

enum class EntityType(val label: String) {
    PRIVATE_LIMITED("Private Limited"),
    LLP("LLP"),
    PARTNERSHIP("Partnership Firm"),
    PROPRIETORSHIP("Proprietorship"),
    INDIVIDUAL("Individual / HUF"),
    TRUST("Trust / Society"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): EntityType =
            entries.firstOrNull { it.name == raw } ?: PRIVATE_LIMITED
    }
}

enum class InvoiceType(val label: String, val pdfHeader: String) {
    TAX_INVOICE("Tax Invoice (GST)", "TAX INVOICE"),
    BILL_OF_SUPPLY("Professional Fee Bill", "PROFESSIONAL FEE BILL");

    companion object {
        fun fromRaw(raw: String?): InvoiceType =
            entries.firstOrNull { it.name == raw } ?: TAX_INVOICE
    }
}

enum class TaxMode(val label: String) {
    INTRA_STATE("Intra-State (CGST + SGST)"),
    INTER_STATE("Inter-State (IGST)"),
    NON_GST("Non-GST / Exempt");

    companion object {
        fun fromRaw(raw: String?): TaxMode =
            entries.firstOrNull { it.name == raw } ?: INTRA_STATE
    }
}

enum class InvoiceStatus(val label: String) {
    DRAFT("Draft"),
    ISSUED("Issued"),
    PARTIALLY_PAID("Partially Paid"),
    PAID("Paid"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): InvoiceStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class PaymentMode(val label: String) {
    NEFT_RTGS("NEFT / RTGS"),
    UPI("UPI"),
    IMPS("IMPS"),
    CHEQUE("Cheque"),
    BANK_TRANSFER("Bank Transfer"),
    CASH("Cash");

    companion object {
        fun fromRaw(raw: String?): PaymentMode =
            entries.firstOrNull { it.name == raw } ?: NEFT_RTGS
    }
}

object ReminderCadence {
    val options: List<Pair<Long, String>> = listOf(
        1L to "Daily",
        3L to "Every 3 Days",
        7L to "Weekly (7d)",
        15L to "Every 15 Days"
    )

    fun labelFor(days: Long): String = when (days) {
        1L -> "Daily"
        3L -> "Every 3 days"
        7L -> "Weekly"
        15L -> "Every 15 days"
        else -> "Every $days days"
    }
}

@Keep
@IgnoreExtraProperties
data class FirmProfile(
    @DocumentId val id: String = "default",
    val userId: String = "",
    val firmName: String = "B Square and Associates",
    val subtitle: String = "Tax & Management Services",
    val partnerName: String = DEFAULT_SIGNATORY_NAME,
    val membershipNo: String = "",
    val frn: String = "",
    val gstin: String = "",
    val pan: String = "",
    val address: String = "",
    val stateName: String = "Maharashtra",
    val stateCode: String = "27",
    val phone: String = "",
    val email: String = SUPPORT_EMAIL,
    val bankName: String = "",
    val accountNo: String = "",
    val ifscCode: String = "",
    val upiId: String = "",
    val invoicePrefix: String = "BSA/26-27/",
    val nextInvoiceNumber: Long = 1L,
    val defaultGstPercent: Long = 0L,
    val defaultPaymentTerms: String = "Payment due within 15 days of invoice date. Please quote invoice number on remittance.",
    val gstEnabled: Boolean = false,
    val autoEmailOnIssue: Boolean = true,
    val defaultReminderEnabled: Boolean = true,
    val defaultReminderIntervalDays: Long = 3L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun formatNextInvoiceNumber(): String {
        val padded = nextInvoiceNumber.coerceAtLeast(1L).toString().padStart(3, '0')
        return "$invoicePrefix$padded"
    }

    fun resolvedHeaderEmail(): String {
        val cleaned = email.trim()
        return if (cleaned.isBlank() || MemberIdentityUtils.isSuperAdminEmail(cleaned)) {
            SUPPORT_EMAIL
        } else {
            cleaned
        }
    }

    fun resolvedSignatoryName(): String =
        partnerName.trim().ifBlank { DEFAULT_SIGNATORY_NAME }

    companion object {
        const val SUPPORT_EMAIL = "bsquareandassociates@gmail.com"
        const val DEFAULT_SIGNATORY_NAME = "Balamuruga B"
    }
}

@Keep
@IgnoreExtraProperties
data class Client(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val entityType: String = EntityType.PRIVATE_LIMITED.name,
    val contactPerson: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val gstin: String = "",
    val pan: String = "",
    val stateName: String = "Maharashtra",
    val stateCode: String = "27",
    val notes: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedEntityType: EntityType get() = EntityType.fromRaw(entityType)
}

@Keep
@IgnoreExtraProperties
data class InvoiceLineItem(
    val description: String = "",
    val sacCode: String = "998231",
    val period: String = "",
    val quantity: Long = 1L,
    val ratePaise: Long = 0L,
    val discountPaise: Long = 0L,
    val gstPercent: Long = 0L,
    val taxablePaise: Long = 0L,
    val taxPaise: Long = 0L,
    val totalPaise: Long = 0L
) {
    fun grossPaise(): Long = quantity.coerceAtLeast(1L) * ratePaise.coerceAtLeast(0L)

    fun toMap(): Map<String, Any> = mapOf(
        "description" to description.trim().take(200),
        "sacCode" to sacCode.trim().take(16),
        "period" to period.trim().take(40),
        "quantity" to quantity.coerceIn(1L, 9999L),
        "ratePaise" to ratePaise.coerceAtLeast(0L),
        "discountPaise" to discountPaise.coerceAtLeast(0L),
        "gstPercent" to gstPercent.coerceIn(0L, 28L),
        "taxablePaise" to taxablePaise.coerceAtLeast(0L),
        "taxPaise" to taxPaise.coerceAtLeast(0L),
        "totalPaise" to totalPaise.coerceAtLeast(0L)
    )

    companion object {
        fun compute(
            description: String,
            sacCode: String,
            period: String,
            quantity: Long,
            ratePaise: Long,
            gstPercent: Long,
            applyGst: Boolean,
            discountPaise: Long = 0L
        ): InvoiceLineItem {
            val safeQty = quantity.coerceIn(1L, 9999L)
            val safeRate = ratePaise.coerceAtLeast(0L)
            val gross = safeQty * safeRate
            val safeDiscount = discountPaise.coerceIn(0L, gross)
            val effectiveGst = if (applyGst) gstPercent.coerceIn(0L, 28L) else 0L
            val taxable = (gross - safeDiscount).coerceAtLeast(0L)
            val tax = ((taxable.toDouble() * effectiveGst) / 100.0).roundToLong()
            return InvoiceLineItem(
                description = description.trim(),
                sacCode = sacCode.trim(),
                period = period.trim(),
                quantity = safeQty,
                ratePaise = safeRate,
                discountPaise = safeDiscount,
                gstPercent = effectiveGst,
                taxablePaise = taxable,
                taxPaise = tax,
                totalPaise = taxable + tax
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class ReimbursementItem(
    val description: String = "",
    val category: String = "Statutory / Govt Fee",
    val referenceNo: String = "",
    val amountPaise: Long = 0L
) {
    fun toMap(): Map<String, Any> = mapOf(
        "description" to description.trim().take(200),
        "category" to category.trim().take(60),
        "referenceNo" to referenceNo.trim().take(80),
        "amountPaise" to amountPaise.coerceAtLeast(0L)
    )
}

@Keep
@IgnoreExtraProperties
data class Invoice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val invoiceNumber: String = "",
    val invoiceType: String = InvoiceType.BILL_OF_SUPPLY.name,
    val clientId: String = "",
    val clientName: String = "",
    val clientEmail: String = "",
    val clientGstin: String = "",
    val clientPan: String = "",
    val clientAddress: String = "",
    val clientStateName: String = "",
    val clientStateCode: String = "",
    val financialYear: String = "FY 2026-27",
    val issueDate: String = DateUtils.todayIso(),
    val dueDate: String = DateUtils.plusDaysIso(15),
    val taxMode: String = TaxMode.NON_GST.name,
    val items: List<InvoiceLineItem> = emptyList(),
    val discountPaise: Long = 0L,
    val reimbursements: List<ReimbursementItem> = emptyList(),
    val reimbursementPaise: Long = 0L,
    val subtotalPaise: Long = 0L,
    val cgstPaise: Long = 0L,
    val sgstPaise: Long = 0L,
    val igstPaise: Long = 0L,
    val totalTaxPaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val amountPaidPaise: Long = 0L,
    val tdsDeductedPaise: Long = 0L,
    val status: String = InvoiceStatus.DRAFT.name,
    val notes: String = "",
    val reminderEnabled: Boolean = true,
    val reminderIntervalDays: Long = 3L,
    val initialEmailSentDate: String = "",
    val lastReminderSentDate: String = "",
    val reminderCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: InvoiceStatus get() = InvoiceStatus.fromRaw(status)
    val parsedType: InvoiceType get() = InvoiceType.fromRaw(invoiceType)
    val parsedTaxMode: TaxMode get() = TaxMode.fromRaw(taxMode)

    fun effectiveDiscountPaise(): Long =
        if (discountPaise > 0L) discountPaise else items.sumOf { it.discountPaise.coerceAtLeast(0L) }

    fun grossSubtotalPaise(): Long = subtotalPaise + effectiveDiscountPaise()

    fun effectiveReimbursementPaise(): Long =
        if (reimbursementPaise > 0L) reimbursementPaise else reimbursements.sumOf { it.amountPaise.coerceAtLeast(0L) }

    val hasReimbursements: Boolean
        get() = effectiveReimbursementPaise() > 0L || reimbursements.isNotEmpty()

    /** Professional fee total (incl. GST, strictly excluding pure-agent reimbursements). */
    val feeTotalInclTaxPaise: Long
        get() = (subtotalPaise + totalTaxPaise).coerceAtLeast(0L)

    val settledPaise: Long get() = amountPaidPaise + tdsDeductedPaise
    val balanceDuePaise: Long get() = (grandTotalPaise - settledPaise).coerceAtLeast(0L)

    val isUnpaidOpen: Boolean
        get() = (parsedStatus == InvoiceStatus.ISSUED || parsedStatus == InvoiceStatus.PARTIALLY_PAID) &&
            balanceDuePaise > 0L

    fun isOverdue(todayIso: String = DateUtils.todayIso()): Boolean {
        if (!isUnpaidOpen) return false
        return dueDate.isNotBlank() && dueDate < todayIso
    }

    fun daysPastDue(todayIso: String = DateUtils.todayIso()): Int =
        DateUtils.daysBetweenIso(dueDate, todayIso)

    fun nextReminderDateIso(): String? {
        if (!isUnpaidOpen || !reminderEnabled) return null
        val interval = reminderIntervalDays.coerceIn(1L, 30L).toInt()
        if (lastReminderSentDate.length == 10) {
            return DateUtils.addDaysToIso(lastReminderSentDate, interval)
        }
        val anchor = if (initialEmailSentDate.length == 10) initialEmailSentDate else issueDate
        val scheduled = DateUtils.addDaysToIso(anchor, interval)
        return if (dueDate.length == 10 && dueDate < scheduled) dueDate else scheduled
    }

    fun isReminderDue(todayIso: String = DateUtils.todayIso()): Boolean {
        val next = nextReminderDateIso() ?: return false
        return next <= todayIso
    }

    fun resolvedClientEmail(clients: List<Client>): String =
        clientEmail.trim().ifEmpty {
            clients.firstOrNull { it.id == clientId }?.email?.trim().orEmpty()
        }

    val canEdit: Boolean
        get() = (parsedStatus == InvoiceStatus.DRAFT || parsedStatus == InvoiceStatus.ISSUED) &&
            amountPaidPaise == 0L && tdsDeductedPaise == 0L

    val canRecordPayment: Boolean
        get() = (parsedStatus == InvoiceStatus.ISSUED || parsedStatus == InvoiceStatus.PARTIALLY_PAID) &&
            balanceDuePaise > 0L

    val canUndoPayment: Boolean
        get() = (parsedStatus == InvoiceStatus.PARTIALLY_PAID || parsedStatus == InvoiceStatus.PAID) &&
            (amountPaidPaise > 0L || tdsDeductedPaise > 0L)

    val canCancel: Boolean
        get() = (parsedStatus == InvoiceStatus.DRAFT || parsedStatus == InvoiceStatus.ISSUED) &&
            amountPaidPaise == 0L && tdsDeductedPaise == 0L

    val canDelete: Boolean
        get() = (parsedStatus == InvoiceStatus.DRAFT || parsedStatus == InvoiceStatus.CANCELLED) &&
            amountPaidPaise == 0L && tdsDeductedPaise == 0L
}

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val invoiceId: String = "",
    val invoiceNumber: String = "",
    val clientId: String = "",
    val clientName: String = "",
    val amountReceivedPaise: Long = 0L,
    val tdsDeductedPaise: Long = 0L,
    val paymentMode: String = PaymentMode.NEFT_RTGS.name,
    val referenceNo: String = "",
    val paymentDate: String = DateUtils.todayIso(),
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
    val totalSettledPaise: Long get() = amountReceivedPaise + tdsDeductedPaise
}

enum class RetainerFrequency(val label: String, val monthsInterval: Int) {
    MONTHLY("Monthly", 1),
    QUARTERLY("Quarterly", 3),
    HALF_YEARLY("Half-Yearly", 6),
    YEARLY("Yearly", 12);

    companion object {
        fun fromRaw(raw: String?): RetainerFrequency =
            entries.firstOrNull { it.name == raw } ?: MONTHLY
    }
}

@Keep
@IgnoreExtraProperties
data class RecurringRetainer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val clientId: String = "",
    val clientName: String = "",
    val clientEmail: String = "",
    val frequency: String = RetainerFrequency.MONTHLY.name,
    val nextRunDate: String = DateUtils.todayIso(),
    val lastGeneratedDate: String = "",
    val dueDays: Long = 15L,
    val items: List<InvoiceLineItem> = emptyList(),
    val subtotalPaise: Long = 0L,
    val notes: String = "",
    val active: Boolean = true,
    val generatedCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedFrequency: RetainerFrequency get() = RetainerFrequency.fromRaw(frequency)

    fun isDue(todayIso: String = DateUtils.todayIso()): Boolean =
        active && nextRunDate.length == 10 && nextRunDate <= todayIso

    fun resolvedFeePaise(): Long =
        if (subtotalPaise > 0L) subtotalPaise else items.sumOf { it.taxablePaise.coerceAtLeast(0L) }
}

enum class UserRole(
    val label: String,
    val summary: String
) {
    ADMIN("Admin", "Full control: approve expenses, manage users, billing & firm settings"),
    ACCOUNTANT("Accountant", "Create/edit invoices, record payments & TDS, submit expenses"),
    MANAGER("Manager", "Manage clients, issue invoices & reminders, submit expenses"),
    STAFF("Staff", "Submit & track own expenses, view clients and invoices"),
    VIEWER("Viewer", "Read-only access to invoices, expenses & reports");

    val canManageBilling: Boolean
        get() = this == ADMIN || this == ACCOUNTANT || this == MANAGER

    val canRecordPayments: Boolean
        get() = this == ADMIN || this == ACCOUNTANT

    val canSubmitExpenses: Boolean
        get() = this == ADMIN || this == ACCOUNTANT || this == MANAGER || this == STAFF

    val canApproveExpenses: Boolean
        get() = this == ADMIN

    val canManageTeam: Boolean
        get() = this == ADMIN

    val canEditFirmSettings: Boolean
        get() = this == ADMIN

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: VIEWER
    }
}

enum class ExpenseCategory(val label: String) {
    OFFICE_OVERHEAD("Office Overhead"),
    CLIENT_DISBURSEMENT("Client Disbursement"),
    STATUTORY_FEE("Statutory / Govt Fee"),
    TRAVEL("Travel & Conveyance"),
    SOFTWARE_TOOLS("Software & Subscriptions"),
    STAFF_WELFARE("Staff & Admin"),
    UTILITIES("Utilities & Rent"),
    OTHER("Other Expense");

    companion object {
        fun fromRaw(raw: String?): ExpenseCategory =
            entries.firstOrNull { it.name == raw } ?: OFFICE_OVERHEAD
    }
}

enum class ExpenseStatus(val label: String) {
    PENDING("Pending Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): ExpenseStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = ExpenseCategory.OFFICE_OVERHEAD.name,
    val vendorName: String = "",
    val clientId: String = "",
    val clientName: String = "",
    val amountPaise: Long = 0L,
    val gstPaise: Long = 0L,
    val expenseDate: String = DateUtils.todayIso(),
    val paymentMode: String = PaymentMode.UPI.name,
    val referenceNo: String = "",
    val notes: String = "",
    val status: String = ExpenseStatus.PENDING.name,
    val submittedByUid: String = "",
    val submittedByName: String = "",
    val submittedByEmail: String = "",
    val reviewedByUid: String = "",
    val reviewedByName: String = "",
    val reviewedDate: String = "",
    val approvalNotes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCategory: ExpenseCategory get() = ExpenseCategory.fromRaw(category)
    val parsedStatus: ExpenseStatus get() = ExpenseStatus.fromRaw(status)
    val parsedPaymentMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
    val netCostPaise: Long get() = (amountPaise - gstPaise).coerceAtLeast(0L)

    fun canEdit(currentUid: String, currentRole: UserRole): Boolean =
        parsedStatus == ExpenseStatus.PENDING &&
            (currentRole.canApproveExpenses || submittedByUid == currentUid)

    fun canDelete(currentUid: String, currentRole: UserRole): Boolean =
        parsedStatus == ExpenseStatus.PENDING &&
            (currentRole.canApproveExpenses || submittedByUid == currentUid)
}

@Keep
@IgnoreExtraProperties
data class TeamMember(
    @DocumentId val id: String = "",
    val workspaceOwnerId: String = "",
    val memberKey: String = "",
    val displayName: String = "",
    val email: String = "",
    val phone: String = "",
    val role: String = UserRole.STAFF.name,
    val active: Boolean = true,
    val addedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class MemberInvite(
    @DocumentId val id: String = "",
    val workspaceOwnerId: String = "",
    val memberKey: String = "",
    val firmName: String = "B Square and Associates",
    val displayName: String = "",
    val role: String = UserRole.STAFF.name,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class UserSecurityConfig(
    @DocumentId val id: String = "totp",
    val userId: String = "",
    val totpEnabled: Boolean = false,
    val totpSecret: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class WorkspaceOption(
    val ownerUid: String,
    val firmName: String,
    val role: UserRole,
    val isPersonal: Boolean
)

object MemberIdentityUtils {
    const val SUPER_ADMIN_EMAIL = "balathegreat5599@gmail.com"
    private val validMemberKeyRegex = Regex("^[a-zA-Z0-9._%+\\-@]{3,120}$")

    fun normalizeEmail(raw: String): String = raw.trim().lowercase(Locale.US)

    fun isSuperAdminEmail(email: String?): Boolean =
        email?.trim()?.equals(SUPER_ADMIN_EMAIL, ignoreCase = true) == true

    fun normalizePhoneE164(raw: String, defaultCountryCode: String = "+91"): String {
        val stripped = raw.trim().replace(Regex("[\\s\\-()]"), "")
        if (stripped.isEmpty()) return ""
        val digitsOnly = stripped.removePrefix("+").filter { it.isDigit() }
        if (digitsOnly.length < 7) return ""
        return when {
            stripped.startsWith("+") -> "+$digitsOnly"
            digitsOnly.length == 10 -> "$defaultCountryCode$digitsOnly"
            digitsOnly.length == 11 && digitsOnly.startsWith("0") -> "$defaultCountryCode${digitsOnly.drop(1)}"
            else -> "+$digitsOnly"
        }
    }

    fun isValidMemberKey(key: String): Boolean = validMemberKeyRegex.matches(key)

    fun buildInviteDocId(workspaceOwnerId: String, memberKey: String): String {
        val safeKey = memberKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val raw = "${workspaceOwnerId}_${safeKey}"
        return raw.take(120)
    }
}

data class CaServicePreset(
    val title: String,
    val sacCode: String,
    val defaultRateRupees: Long,
    val defaultGstPercent: Long,
    val category: String
)

object CaServiceCatalog {
    val presets: List<CaServicePreset> = listOf(
        CaServicePreset("Income Tax Return (ITR) Preparation & Filing", "998231", 5000, 18, "Direct Tax"),
        CaServicePreset("Monthly GST Return Filing (GSTR-1 / 3B)", "998232", 4500, 18, "GST"),
        CaServicePreset("GST Registration & Amendment", "998232", 3500, 18, "GST"),
        CaServicePreset("GST Annual Reconciliation (GSTR-9)", "998232", 12000, 18, "GST"),
        CaServicePreset("TDS / TCS Quarterly Return Filing", "998232", 3500, 18, "Direct Tax"),
        CaServicePreset("Accounting & Bookkeeping Retainer", "998222", 12000, 18, "Accounting"),
        CaServicePreset("Payroll & PF / ESI Compliance", "998222", 6000, 18, "Compliance"),
        CaServicePreset("ROC / MCA Compliance Assistance", "998222", 8000, 18, "Corporate"),
        CaServicePreset("Management Consulting & Business Advisory", "998311", 15000, 18, "Management"),
        CaServicePreset("Financial Modeling & MIS Reporting", "998311", 18000, 18, "Management"),
        CaServicePreset("MSME / Udyam / Business Registration", "998311", 3000, 18, "Registration"),
        CaServicePreset("Project Report & CMA Data Preparation", "998224", 15000, 18, "Advisory")
    )
}

data class ReimbursementPreset(
    val title: String,
    val category: String,
    val refHint: String
)

object ReimbursementCatalog {
    val presets: List<ReimbursementPreset> = listOf(
        ReimbursementPreset("Income Tax Challan Paid", "Income Tax Challan", "CIN / BSR / Challan No."),
        ReimbursementPreset("GST Challan Paid", "GST Challan", "CPIN / CIN"),
        ReimbursementPreset("ROC / MCA Filing Fee", "ROC / MCA Fee", "SRN"),
        ReimbursementPreset("Late Fee / Penalty Paid", "Late Fee / Penalty", "Challan / Ref No."),
        ReimbursementPreset("Stamp Duty / Govt. Fee", "Stamp Duty / Govt Fee", "Receipt / GRN No."),
        ReimbursementPreset("Other Third-Party Reimbursement", "Other Reimbursement", "Voucher / Ref No.")
    )
}

data class IndianState(val code: String, val name: String)

object IndianStates {
    val list: List<IndianState> = listOf(
        IndianState("27", "Maharashtra"),
        IndianState("29", "Karnataka"),
        IndianState("33", "Tamil Nadu"),
        IndianState("07", "Delhi"),
        IndianState("24", "Gujarat"),
        IndianState("36", "Telangana"),
        IndianState("19", "West Bengal"),
        IndianState("09", "Uttar Pradesh"),
        IndianState("08", "Rajasthan"),
        IndianState("06", "Haryana"),
        IndianState("32", "Kerala"),
        IndianState("37", "Andhra Pradesh"),
        IndianState("23", "Madhya Pradesh"),
        IndianState("03", "Punjab"),
        IndianState("21", "Odisha"),
        IndianState("10", "Bihar"),
        IndianState("30", "Goa"),
        IndianState("04", "Chandigarh"),
        IndianState("18", "Assam"),
        IndianState("20", "Jharkhand"),
        IndianState("22", "Chhattisgarh"),
        IndianState("05", "Uttarakhand"),
        IndianState("02", "Himachal Pradesh"),
        IndianState("01", "Jammu & Kashmir")
    )
}

object DateUtils {
    private fun newIsoFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    private fun newDisplayFormat() = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)

    fun todayIso(): String = newIsoFormat().format(Date())

    fun plusDaysIso(days: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, days)
        return newIsoFormat().format(cal.time)
    }

    fun addDaysToIso(baseIso: String, days: Int): String {
        if (baseIso.length != 10) return plusDaysIso(days)
        return try {
            val parsed = newIsoFormat().parse(baseIso) ?: return plusDaysIso(days)
            val cal = Calendar.getInstance().apply {
                time = parsed
                add(Calendar.DAY_OF_YEAR, days)
            }
            newIsoFormat().format(cal.time)
        } catch (_: Exception) {
            plusDaysIso(days)
        }
    }

    fun addMonthsToIso(baseIso: String, months: Int): String {
        val anchor = if (isValidIsoDate(baseIso)) baseIso else todayIso()
        return try {
            val parsed = newIsoFormat().parse(anchor) ?: return todayIso()
            val cal = Calendar.getInstance().apply {
                time = parsed
                add(Calendar.MONTH, months)
            }
            newIsoFormat().format(cal.time)
        } catch (_: Exception) {
            todayIso()
        }
    }

    fun formatMonthYear(iso: String): String {
        if (!isValidIsoDate(iso)) return ""
        return try {
            val parsed = newIsoFormat().parse(iso) ?: return ""
            SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(parsed)
        } catch (_: Exception) {
            ""
        }
    }

    fun daysBetweenIso(fromIso: String, toIso: String): Int {
        if (fromIso.length != 10 || toIso.length != 10) return 0
        return try {
            val fmt = newIsoFormat()
            val d1 = fmt.parse(fromIso) ?: return 0
            val d2 = fmt.parse(toIso) ?: return 0
            TimeUnit.MILLISECONDS.toDays(d2.time - d1.time).toInt()
        } catch (_: Exception) {
            0
        }
    }

    fun formatDisplay(iso: String): String {
        if (iso.length != 10) return iso
        return try {
            val parsed = newIsoFormat().parse(iso) ?: return iso
            newDisplayFormat().format(parsed)
        } catch (_: Exception) {
            iso
        }
    }

    fun isValidIsoDate(iso: String): Boolean {
        if (iso.length != 10) return false
        return try {
            val fmt = newIsoFormat()
            val parsed = fmt.parse(iso) ?: return false
            fmt.format(parsed) == iso
        } catch (_: Exception) {
            false
        }
    }

    fun isoToUtcMillis(iso: String): Long? {
        if (!isValidIsoDate(iso)) return null
        return try {
            val utcFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            utcFmt.parse(iso)?.time
        } catch (_: Exception) {
            null
        }
    }

    fun utcMillisToIso(millis: Long): String {
        val utcFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return utcFmt.format(Date(millis))
    }

    fun currentFinancialYear(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) // 0 = Jan, 3 = Apr
        val startYear = if (month >= Calendar.APRIL) year else year - 1
        val endYearShort = (startYear + 1) % 100
        return "FY $startYear-${endYearShort.toString().padStart(2, '0')}"
    }

    fun financialYearOptions(pastYears: Int = 4, futureYears: Int = 2): List<String> {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        val currentStart = if (month >= Calendar.APRIL) year else year - 1
        return ((currentStart - pastYears)..(currentStart + futureYears)).map { start ->
            val endShort = (start + 1) % 100
            "FY $start-${endShort.toString().padStart(2, '0')}"
        }.reversed()
    }
}

object CurrencyFormatter {
    private val indianLocale = Locale("en", "IN")

    fun formatInr(paise: Long, showDecimals: Boolean = true): String {
        val negative = paise < 0
        val absPaise = abs(paise)
        val rupees = absPaise / 100.0
        val nf = NumberFormat.getNumberInstance(indianLocale).apply {
            minimumFractionDigits = if (showDecimals) 2 else 0
            maximumFractionDigits = if (showDecimals) 2 else 0
        }
        val sign = if (negative) "-" else ""
        return "${sign}₹${nf.format(rupees)}"
    }

    fun formatCompactInr(paise: Long): String {
        val rupees = paise / 100.0
        return when {
            abs(rupees) >= 1_00_00_000.0 -> String.format(indianLocale, "₹%.2f Cr", rupees / 1_00_00_000.0)
            abs(rupees) >= 1_00_000.0 -> String.format(indianLocale, "₹%.2f L", rupees / 1_00_000.0)
            else -> formatInr(paise, showDecimals = false)
        }
    }

    fun parseRupeesToPaise(input: String): Long {
        val cleaned = input.replace(",", "").replace("₹", "").trim()
        val parsed = cleaned.toDoubleOrNull() ?: return 0L
        return (parsed * 100.0).roundToLong().coerceAtLeast(0L)
    }

    fun paiseToEditableRupees(paise: Long): String {
        if (paise == 0L) return ""
        return if (paise % 100L == 0L) {
            (paise / 100L).toString()
        } else {
            String.format(Locale.US, "%.2f", paise / 100.0)
        }
    }

    fun amountInWordsIndian(paise: Long): String {
        val safePaise = paise.coerceAtLeast(0L)
        val rupees = safePaise / 100L
        val remPaise = (safePaise % 100L).toInt()
        if (rupees == 0L && remPaise == 0) return "Rupees Zero Only"

        val words = buildString {
            append("Rupees ")
            append(numberToIndianWords(rupees))
            if (remPaise > 0) {
                append(" and ")
                append(numberToIndianWords(remPaise.toLong()))
                append(" Paise")
            }
            append(" Only")
        }
        return words.replace(Regex("\\s+"), " ").trim()
    }

    private val ones = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen"
    )
    private val tens = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    )

    private fun twoDigits(n: Int): String = when {
        n < 20 -> ones[n]
        else -> "${tens[n / 10]} ${ones[n % 10]}".trim()
    }

    private fun threeDigits(n: Int): String {
        val h = n / 100
        val r = n % 100
        return buildString {
            if (h > 0) append("${ones[h]} Hundred")
            if (h > 0 && r > 0) append(" ")
            if (r > 0) append(twoDigits(r))
        }
    }

    private fun numberToIndianWords(num: Long): String {
        if (num == 0L) return "Zero"
        var n = num
        val parts = mutableListOf<String>()
        val crores = (n / 1_00_00_000L).toInt()
        n %= 1_00_00_000L
        if (crores > 0) parts.add("${numberToIndianWords(crores.toLong())} Crore")

        val lakhs = (n / 1_00_000L).toInt()
        n %= 1_00_000L
        if (lakhs > 0) parts.add("${twoDigits(lakhs)} Lakh")

        val thousands = (n / 1_000L).toInt()
        n %= 1_000L
        if (thousands > 0) parts.add("${twoDigits(thousands)} Thousand")

        val remainder = n.toInt()
        if (remainder > 0) parts.add(threeDigits(remainder))
        return parts.joinToString(" ")
    }
}
