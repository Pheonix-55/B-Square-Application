package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.data.DateUtils
import com.example.data.ExpenseCategory
import com.example.data.PaymentMode
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt

data class ScannedReceiptResult(
    val title: String,
    val vendorName: String,
    val amountRupees: Double,
    val gstRupees: Double,
    val expenseDate: String,
    val category: ExpenseCategory,
    val paymentMode: PaymentMode,
    val referenceNo: String,
    val notes: String
)

object ReceiptScannerService {

    private const val TAG = "ReceiptScanner"
    private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
    private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
    private const val PRIMARY_TIMEOUT_MS = 25_000L
    private const val FALLBACK_TIMEOUT_MS = 35_000L
    private const val MAX_IMAGE_DIMENSION = 1280

    private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
    private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
    private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
        "unavailable",
        "overloaded",
        "high demand",
        "resource exhausted",
        "resource_exhausted",
        "quota",
        "rate limit",
        "too many requests",
        "deadline exceeded"
    )

    private val receiptSchema = Schema.obj(
        mapOf(
            "title" to Schema.string("Short clear expense description, e.g. Office Electricity Bill or MCA Filing Challan"),
            "vendorName" to Schema.string("Merchant, supplier, or authority name shown on the receipt"),
            "amountRupees" to Schema.double("Grand total payable or paid amount in Indian Rupees (numeric, e.g. 1450.50)"),
            "gstRupees" to Schema.double("Total GST / CGST+SGST / IGST tax component in Rupees if shown, otherwise 0.0"),
            "expenseDate" to Schema.string("Receipt or invoice date strictly in YYYY-MM-DD format; empty string if unreadable"),
            "category" to Schema.enumeration(
                ExpenseCategory.entries.map { it.name },
                "Best matching expense category for an Indian tax & management firm"
            ),
            "paymentMode" to Schema.enumeration(
                PaymentMode.entries.map { it.name },
                "Payment method indicated on receipt (UPI, NEFT_RTGS, IMPS, CHEQUE, BANK_TRANSFER, or CASH)"
            ),
            "referenceNo" to Schema.string("Invoice number, bill number, receipt number, or UTR reference if visible"),
            "notes" to Schema.string("Concise 1-line summary of key items or GSTIN if shown on the receipt")
        ),
        optionalProperties = listOf("gstRupees", "expenseDate", "referenceNo", "notes")
    )

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = receiptSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency responsive.
        createModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL)
    }

    suspend fun decodeBitmapFromUri(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                @Suppress("DEPRECATION")
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
            rawBitmap?.let { scaleDownIfNeeded(it) }
        }.onFailure { err ->
            Log.e(TAG, "Failed to decode receipt image URI", err)
        }.getOrNull()
    }

    fun scaleDownIfNeeded(bitmap: Bitmap): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= MAX_IMAGE_DIMENSION) return bitmap
        val scale = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    suspend fun scanReceipt(bitmap: Bitmap): Result<ScannedReceiptResult> = runCatching {
        val preparedBitmap = withContext(Dispatchers.Default) {
            scaleDownIfNeeded(bitmap)
        }
        val promptText = """
            Extract structured Indian business expense fields from this bill, receipt, voucher, or challan image.
            Rules:
            - Read exact numbers for grand total amountRupees and GST tax gstRupees (set gstRupees to 0 if no GST is printed).
            - Convert the bill date to YYYY-MM-DD format (if year is 2 digits like 26, interpret as 2026). If unreadable, return empty string.
            - Keep title concise (under 60 characters), describing what was purchased or paid.
            - Pick the closest category and paymentMode from the schema enums.
            - Never invent reference numbers not visible in the image.
        """.trimIndent()

        val rawJson = runWithFallback { model ->
            val sb = StringBuilder()
            val input = content {
                image(preparedBitmap)
                text(promptText)
            }
            model.generateContentStream(input).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString().trim()
        }

        if (rawJson.isBlank()) {
            error("Gemini could not read details from this image. Try a clearer photo.")
        }

        val json = JSONObject(rawJson)
        val amount = json.optDouble("amountRupees", 0.0).takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
        val gst = json.optDouble("gstRupees", 0.0).takeIf { !it.isNaN() && it >= 0.0 && it <= amount } ?: 0.0
        val rawDate = json.optString("expenseDate", "").trim()
        val safeDate = if (DateUtils.isValidIsoDate(rawDate)) rawDate else DateUtils.todayIso()
        val vendor = json.optString("vendorName", "").trim().take(120)
        val title = json.optString("title", "").trim().ifBlank {
            if (vendor.isNotBlank()) "Expense - $vendor" else "Scanned Receipt Expense"
        }.take(160)

        ScannedReceiptResult(
            title = title,
            vendorName = vendor,
            amountRupees = amount,
            gstRupees = gst,
            expenseDate = safeDate,
            category = ExpenseCategory.fromRaw(json.optString("category", "")),
            paymentMode = PaymentMode.fromRaw(json.optString("paymentMode", "")),
            referenceNo = json.optString("referenceNo", "").trim().take(80),
            notes = json.optString("notes", "").trim().take(400)
        )
    }.onFailure { err ->
        if (err is CancellationException) throw err
        Log.e(TAG, "Receipt scan failed", err)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (model: GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary receipt scan timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary receipt scan hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }
}
