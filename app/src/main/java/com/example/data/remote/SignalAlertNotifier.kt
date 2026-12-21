package com.example.data.remote

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.AuditVerdict
import com.example.data.model.TelegramSignalEntity

object SignalAlertNotifier {
    const val CHANNEL_ID = "swingpulse_signal_alerts"
    private const val CHANNEL_NAME = "Audited Trading Signal Alerts"
    private const val CHANNEL_DESC = "High-priority alerts when incoming Telegram signals complete risk audit."

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_DESC
                enableVibration(true)
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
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

    fun sendSignalAlert(context: Context, signal: TelegramSignalEntity, currencySymbol: String): Boolean {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return false

        val verdictIcon = when (signal.verdict) {
            AuditVerdict.PASS.name -> "PASS"
            AuditVerdict.CAUTION.name -> "CAUTION"
            else -> "HIGH RISK"
        }

        val title = "[$verdictIcon • ${signal.auditScore}/100] ${signal.direction} ${signal.symbol}"
        val body = buildString {
            if (signal.entryPrice > 0) append("Entry $currencySymbol${"%.1f".format(signal.entryPrice)}")
            if (signal.stopLoss > 0) append(" • SL $currencySymbol${"%.1f".format(signal.stopLoss)}")
            if (signal.riskRewardRatio > 0) append(" • R:R ${"%.2f".format(signal.riskRewardRatio)}")
            if (signal.recommendedQty > 0) append(" • Qty ${signal.recommendedQty}")
            append("\n${signal.auditSummary}")
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_tab", "signals")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            signal.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_pulse)
            .setContentTitle(title)
            .setContentText(signal.auditSummary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(
                (System.currentTimeMillis() % 100_000).toInt(),
                notification
            )
            true
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    fun sendPriceAlert(
        context: Context,
        rule: com.example.data.local.PriceAlertRule,
        currentPrice: Double,
        currencySymbol: String
    ): Boolean {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return false

        val title = "${rule.symbol} hit ${rule.label}"
        val body = "${rule.symbol} is now $currencySymbol${"%.2f".format(currentPrice)} (${rule.condition.label} $currencySymbol${"%.2f".format(rule.targetPrice)})"

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_tab", "scan")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            rule.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_pulse)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(
                (rule.id.hashCode() and 0x7FFFFFFF),
                notification
            )
            true
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }
}
