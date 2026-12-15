package com.example.mail

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.CurrencyFormatter
import com.example.data.DateUtils
import com.example.data.Invoice
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

object ReminderNotificationHelper {
    const val CHANNEL_ID = "bsquare_payment_reminders"
    const val NOTIFICATION_ID = 4201
    const val EXTRA_REMINDER_INVOICE_ID = "extra_reminder_invoice_id"
    const val EXTRA_OPEN_REMINDERS = "extra_open_reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Invoice Payment Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts when unpaid invoices are due for a client payment reminder email."
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun postDueRemindersNotification(context: Context, dueInvoices: List<Invoice>) {
        if (dueInvoices.isEmpty()) {
            cancelNotification(context)
            return
        }
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val totalPending = dueInvoices.sumOf { it.balanceDuePaise }
        val single = dueInvoices.singleOrNull()

        val title = if (single != null) {
            "Reminder Mail Due — ${single.invoiceNumber}"
        } else {
            "${dueInvoices.size} Payment Reminder Mails Due"
        }

        val contentText = if (single != null) {
            "${single.clientName} • ${CurrencyFormatter.formatInr(single.balanceDuePaise)} pending (Due ${DateUtils.formatDisplay(single.dueDate)}). Tap to send reminder."
        } else {
            "Total ${CurrencyFormatter.formatInr(totalPending)} pending across ${dueInvoices.size} unpaid invoices. Tap to send reminder emails."
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_REMINDERS, true)
            if (single != null) {
                putExtra(EXTRA_REMINDER_INVOICE_ID, single.id)
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (se: SecurityException) {
            Log.w("ReminderNotif", "Notification permission missing", se)
        }
    }

    fun cancelNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}

object PaymentReminderScheduler {
    private const val UNIQUE_WORK_NAME = "bsquare_periodic_payment_reminder_check"

    fun scheduleDailyCheck(context: Context) {
        ReminderNotificationHelper.ensureChannel(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = PeriodicWorkRequestBuilder<PaymentReminderWorker>(
            12L,
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }

    fun cancelScheduledCheck(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        ReminderNotificationHelper.cancelNotification(context)
    }
}

class PaymentReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = Firebase.auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            return Result.success()
        }
        return try {
            val databaseId = applicationContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            val snapshot = db.collection("users")
                .document(uid)
                .collection("invoices")
                .get()
                .await()

            val today = DateUtils.todayIso()
            val dueInvoices = snapshot.toObjects(
                Invoice::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).filter { it.isReminderDue(today) }

            if (dueInvoices.isNotEmpty()) {
                ReminderNotificationHelper.postDueRemindersNotification(applicationContext, dueInvoices)
            } else {
                ReminderNotificationHelper.cancelNotification(applicationContext)
            }
            Result.success()
        } catch (e: Exception) {
            Log.w("PaymentReminderWorker", "Reminder check failed", e)
            Result.retry()
        }
    }
}
