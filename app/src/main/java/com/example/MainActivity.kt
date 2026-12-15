package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ai.configureAppCheck
import com.example.mail.ReminderNotificationHelper
import com.example.ui.AppContent
import com.example.ui.theme.BSquareTheme

class MainActivity : ComponentActivity() {
    private var deepLinkReminderInvoiceId by mutableStateOf<String?>(null)
    private var openRemindersRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        handleNotificationIntent(intent)
        enableEdgeToEdge()
        setContent {
            BSquareTheme {
                AppContent(
                    deepLinkReminderInvoiceId = deepLinkReminderInvoiceId,
                    openRemindersRequested = openRemindersRequested,
                    onConsumeDeepLink = {
                        deepLinkReminderInvoiceId = null
                        openRemindersRequested = false
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val invoiceId = intent.getStringExtra(ReminderNotificationHelper.EXTRA_REMINDER_INVOICE_ID)
        val openReminders = intent.getBooleanExtra(ReminderNotificationHelper.EXTRA_OPEN_REMINDERS, false)
        if (!invoiceId.isNullOrBlank()) {
            deepLinkReminderInvoiceId = invoiceId
            openRemindersRequested = false
        } else if (openReminders) {
            openRemindersRequested = true
        }
    }
}
