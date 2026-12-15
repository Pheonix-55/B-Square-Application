package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.ExpenseStatus
import com.example.data.InvoiceStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "GeminiChatVM"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_HISTORY_TURNS = 16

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
    "deadline exceeded",
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val isThinking: Boolean = false,
    val isStreaming: Boolean = false,
    val timestampLabel: String = currentTimeLabel()
)

data class GeminiChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isResponding: Boolean = false,
    val includePracticeContext: Boolean = true,
    val errorMessage: String? = null,
    val lastFailedPrompt: String? = null,
    val activeModelLabel: String = "Gemini"
)

object PracticeContextBuilder {
    fun build(snapshot: BillingSnapshot): String {
        val profile = snapshot.firmProfile
        val metrics = snapshot.metrics
        val today = DateUtils.todayIso()

        val overdueInvoices = snapshot.invoices
            .filter { it.isOverdue(today) }
            .sortedByDescending { it.balanceDuePaise }
            .take(8)

        val openInvoices = snapshot.invoices
            .filter {
                it.parsedStatus == InvoiceStatus.ISSUED ||
                    it.parsedStatus == InvoiceStatus.PARTIALLY_PAID
            }
            .sortedByDescending { it.balanceDuePaise }
            .take(8)

        val clientSummaryLines = snapshot.clients
            .filter { it.active }
            .map { client ->
                val clientInvoices = snapshot.invoices.filter {
                    it.clientId == client.id &&
                        it.parsedStatus != InvoiceStatus.CANCELLED &&
                        it.parsedStatus != InvoiceStatus.DRAFT
                }
                val billed = clientInvoices.sumOf { it.grandTotalPaise }
                val due = clientInvoices.sumOf { it.balanceDuePaise }
                Triple(client.name, billed, due)
            }
            .sortedByDescending { it.third }
            .take(8)

        val pendingExpenses = snapshot.expenses
            .filter { it.parsedStatus == ExpenseStatus.PENDING }
            .take(5)

        return buildString {
            appendLine("[LIVE WORKSPACE LEDGER SNAPSHOT — Date: $today]")
            appendLine("Firm: ${profile.firmName.ifBlank { "B Square and Associates" }} (${profile.subtitle.ifBlank { "Tax & Management Services" }})")
            appendLine("Support Email: ${profile.email.ifBlank { "bsquareandassociates@gmail.com" }}")
            appendLine("Tax Registration Mode: ${if (profile.gstEnabled) "GST Registered (GSTIN: ${profile.gstin.ifBlank { "Not entered" }})" else "Non-GST (Not registered for GST)"}")
            appendLine("Financial Year: ${DateUtils.currentFinancialYear()}")
            appendLine("Summary Metrics:")
            appendLine("- Active Clients: ${metrics.clientCount}")
            appendLine("- Issued Bills: ${metrics.activeInvoiceCount} (Drafts: ${metrics.draftCount}, Overdue: ${metrics.overdueCount})")
            appendLine("- Total Billed: ${CurrencyFormatter.formatInr(metrics.totalBilledPaise)}")
            appendLine("- Fees Collected: ${CurrencyFormatter.formatInr(metrics.totalCollectedPaise)}")
            appendLine("- TDS Deducted u/s 194J: ${CurrencyFormatter.formatInr(metrics.totalTdsPaise)}")
            appendLine("- Total Outstanding Balance: ${CurrencyFormatter.formatInr(metrics.totalOutstandingPaise)}")
            if (profile.gstEnabled || metrics.totalGstBilledPaise > 0L) {
                appendLine("- Total GST Billed: ${CurrencyFormatter.formatInr(metrics.totalGstBilledPaise)}")
            }
            appendLine("- Approved Expenses: ${CurrencyFormatter.formatInr(metrics.approvedExpensePaise)}")
            appendLine("- Pending Expense Approvals: ${metrics.pendingExpenseCount} (${CurrencyFormatter.formatInr(metrics.pendingExpensePaise)})")

            if (overdueInvoices.isNotEmpty()) {
                appendLine("Overdue Invoices (top ${overdueInvoices.size}):")
                overdueInvoices.forEach { inv ->
                    appendLine("  * ${inv.invoiceNumber} | ${inv.clientName} | Due: ${CurrencyFormatter.formatInr(inv.balanceDuePaise)} | ${inv.daysPastDue(today)}d overdue | Due Date: ${inv.dueDate}")
                }
            } else if (openInvoices.isNotEmpty()) {
                appendLine("Open Unpaid Invoices (top ${openInvoices.size}):")
                openInvoices.forEach { inv ->
                    appendLine("  * ${inv.invoiceNumber} | ${inv.clientName} | Due: ${CurrencyFormatter.formatInr(inv.balanceDuePaise)} | Due Date: ${inv.dueDate}")
                }
            } else {
                appendLine("Open Unpaid Invoices: None (all issued invoices settled or none created yet).")
            }

            if (clientSummaryLines.isNotEmpty()) {
                appendLine("Top Clients (Billed / Balance Due):")
                clientSummaryLines.forEach { (name, billed, due) ->
                    appendLine("  * $name: Billed ${CurrencyFormatter.formatInr(billed)}, Due ${CurrencyFormatter.formatInr(due)}")
                }
            }

            if (pendingExpenses.isNotEmpty()) {
                appendLine("Pending Expenses:")
                pendingExpenses.forEach { exp ->
                    appendLine("  * ${exp.title} (${exp.category}): ${CurrencyFormatter.formatInr(exp.amountPaise)} by ${exp.submittedByName.ifBlank { "Team" }}")
                }
            }
            appendLine("[END SNAPSHOT]")
        }
    }
}

class GeminiChatViewModel : ViewModel() {

    private val sharedSystemInstruction: Content = content {
        text(
            """
            You are the B Square AI Assistant, an intelligent Gemini assistant built into the B Square mobile app for B Square and Associates (Tax & Management Services, India).
            Help users with:
            1. Answering questions about their live workspace invoices, unpaid balances, client summaries, collections, TDS u/s 194J, and expenses whenever a [LIVE WORKSPACE LEDGER SNAPSHOT] is provided.
            2. Drafting polished client emails, payment reminders, fee proposals, and engagement notes tailored to B Square and Associates (sign off with "Regards,\nBalamuruga B\nB Square and Associates", email: bsquareandassociates@gmail.com).
            3. Explaining Indian tax, billing, accounting, Non-GST vs GST compliance, TDS sections, and business management concepts clearly and concisely.
            4. Answering any general questions helpfully like a standard Gemini assistant.

            Style guidelines:
            - Be clear, concise, practical, and well-structured using short paragraphs or simple bullet points.
            - Format Indian currency amounts cleanly using INR (₹) when discussing billing figures.
            - Never invent invoice numbers, client names, or amounts that are not present in the provided snapshot.
            - When giving statutory tax or legal guidance, include a brief reminder to verify against the latest statutory circular/Act for final filing.
            """.trimIndent()
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedSystemInstruction
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency responsive.
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private val conversationHistory = mutableListOf<Content>()
    private var activeGenerationJob: Job? = null

    private val _uiState = MutableStateFlow(GeminiChatUiState())
    val uiState: StateFlow<GeminiChatUiState> = _uiState.asStateFlow()

    fun togglePracticeContext() {
        _uiState.update { it.copy(includePracticeContext = !it.includePracticeContext) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null, lastFailedPrompt = null) }
    }

    fun clearConversation() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        conversationHistory.clear()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                isResponding = false,
                errorMessage = null,
                lastFailedPrompt = null,
                activeModelLabel = "Gemini"
            )
        }
    }

    fun stopGenerating() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _uiState.update { state ->
            val cleaned = state.messages.mapNotNull { msg ->
                when {
                    !msg.isUser && msg.isThinking && msg.text.isBlank() -> null
                    !msg.isUser && (msg.isStreaming || msg.isThinking) ->
                        msg.copy(isThinking = false, isStreaming = false)
                    else -> msg
                }
            }
            state.copy(messages = cleaned, isResponding = false)
        }
    }

    fun sendMessage(rawPrompt: String, snapshot: BillingSnapshot) {
        val trimmedPrompt = rawPrompt.trim()
        if (trimmedPrompt.isEmpty() || _uiState.value.isResponding) return

        val includeContext = _uiState.value.includePracticeContext
        val modelPrompt = if (includeContext) {
            "${PracticeContextBuilder.build(snapshot)}\n\nUser Question:\n$trimmedPrompt"
        } else {
            trimmedPrompt
        }

        val userMessage = ChatMessage(isUser = true, text = trimmedPrompt)
        val assistantPlaceholder = ChatMessage(
            isUser = false,
            text = "",
            isThinking = true,
            isStreaming = true
        )

        _uiState.update { state ->
            state.copy(
                messages = state.messages + userMessage + assistantPlaceholder,
                isResponding = true,
                errorMessage = null,
                lastFailedPrompt = null
            )
        }

        activeGenerationJob = viewModelScope.launch {
            try {
                val (replyText, usedFallback) = runWithFallback { model, isFallback ->
                    // Reset assistant placeholder when switching from primary to fallback
                    updateAssistantMessage(assistantPlaceholder.id) {
                        it.copy(text = "", isThinking = true, isStreaming = true)
                    }
                    _uiState.update {
                        it.copy(activeModelLabel = if (isFallback) "Gemini Flash-Lite" else "Gemini")
                    }

                    val chat = model.startChat(history = conversationHistory.toList())
                    val accumulated = StringBuilder()
                    chat.sendMessageStream(modelPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                            val liveText = accumulated.toString()
                            updateAssistantMessage(assistantPlaceholder.id) {
                                it.copy(
                                    text = liveText,
                                    isThinking = false,
                                    isStreaming = true
                                )
                            }
                        }
                    }
                    accumulated.toString() to isFallback
                }

                if (replyText.isNotBlank()) {
                    conversationHistory.add(content("user") { text(trimmedPrompt) })
                    conversationHistory.add(content("model") { text(replyText) })
                    trimHistoryIfNeeded()

                    updateAssistantMessage(assistantPlaceholder.id) {
                        it.copy(
                            text = replyText.trim(),
                            isThinking = false,
                            isStreaming = false
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isResponding = false,
                            activeModelLabel = if (usedFallback) "Gemini Flash-Lite" else "Gemini"
                        )
                    }
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Received chat reply (${replyText.length} chars, fallback=$usedFallback)")
                    }
                } else {
                    removeMessage(assistantPlaceholder.id)
                    _uiState.update {
                        it.copy(
                            isResponding = false,
                            errorMessage = "Gemini returned an empty response. Please try again.",
                            lastFailedPrompt = trimmedPrompt
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini chat timed out after fallback attempt", e)
                removeMessage(assistantPlaceholder.id)
                _uiState.update {
                    it.copy(
                        isResponding = false,
                        errorMessage = "Request timed out. Please check your connection and try again.",
                        lastFailedPrompt = trimmedPrompt
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini chat request failed", e)
                removeMessage(assistantPlaceholder.id)
                _uiState.update {
                    it.copy(
                        isResponding = false,
                        errorMessage = e.localizedMessage?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Unable to reach Gemini right now. Please try again.",
                        lastFailedPrompt = trimmedPrompt
                    )
                }
            } finally {
                activeGenerationJob = null
            }
        }
    }

    fun retryLastMessage(snapshot: BillingSnapshot) {
        val prompt = _uiState.value.lastFailedPrompt ?: return
        // Remove the failed trailing user bubble before resending cleanly
        _uiState.update { state ->
            val trimmedList = if (state.messages.lastOrNull()?.isUser == true &&
                state.messages.last().text == prompt
            ) {
                state.messages.dropLast(1)
            } else {
                state.messages
            }
            state.copy(
                messages = trimmedList,
                errorMessage = null,
                lastFailedPrompt = null
            )
        }
        sendMessage(prompt, snapshot)
    }

    private fun updateAssistantMessage(messageId: String, transform: (ChatMessage) -> ChatMessage) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == messageId) transform(msg) else msg
                }
            )
        }
    }

    private fun removeMessage(messageId: String) {
        _uiState.update { state ->
            state.copy(messages = state.messages.filterNot { it.id == messageId })
        }
    }

    private fun trimHistoryIfNeeded() {
        val maxEntries = MAX_HISTORY_TURNS * 2
        while (conversationHistory.size > maxEntries) {
            conversationHistory.removeAt(0)
        }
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
        block: suspend (model: GenerativeModel, isFallback: Boolean) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel, false) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel, true) }
    }
}

private fun currentTimeLabel(): String =
    SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
