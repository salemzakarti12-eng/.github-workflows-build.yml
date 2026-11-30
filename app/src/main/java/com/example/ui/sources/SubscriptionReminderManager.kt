package com.example.ui.sources

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.IptvSource
import com.example.ui.locale.LocalAppLanguage
import com.example.ui.locale.LocalAppStrings
import com.example.ui.locale.isRtlLanguage
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.Slate300
import com.example.ui.theme.Slate900
import com.example.ui.theme.Slate950
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SubscriptionReminder(
    val stageKey: String,       // "30d", "15d", "3d", "expired"
    val daysRemaining: Long,
    val isUrgent: Boolean
)

object SubscriptionReminderManager {

    fun checkReminder(context: Context, source: IptvSource?): SubscriptionReminder? {
        val expStr = source?.expirationDate?.trim() ?: return null
        if (expStr.isBlank() ||
            expStr.equals("Unlimited", ignoreCase = true) ||
            expStr.equals("Permanent Demo", ignoreCase = true)
        ) {
            return null
        }

        val expMillis = try {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(expStr)?.time
        } catch (_: Exception) {
            null
        } ?: return null

        val nowMillis = System.currentTimeMillis()
        val diffMillis = expMillis - nowMillis
        val daysLeft = TimeUnit.MILLISECONDS.toDays(diffMillis)

        val stage = when {
            daysLeft < 0L -> "expired"
            daysLeft <= 3L -> "3d"
            daysLeft <= 15L -> "15d"
            daysLeft <= 30L -> "30d"
            else -> return null
        }

        val prefs = context.getSharedPreferences("hypnostream_prefs", Context.MODE_PRIVATE)
        val ackKey = "sub_reminder_ack_${source.id}_${expStr}_$stage"
        if (prefs.getBoolean(ackKey, false)) {
            return null
        }

        return SubscriptionReminder(
            stageKey = stage,
            daysRemaining = daysLeft,
            isUrgent = daysLeft <= 3L
        )
    }

    fun dismissReminder(context: Context, source: IptvSource?, reminder: SubscriptionReminder) {
        val expStr = source?.expirationDate?.trim() ?: return
        val prefs = context.getSharedPreferences("hypnostream_prefs", Context.MODE_PRIVATE)
        val ackKey = "sub_reminder_ack_${source.id}_${expStr}_${reminder.stageKey}"
        prefs.edit().putBoolean(ackKey, true).apply()
    }
}

@Composable
fun SubscriptionExpiryDialog(
    source: IptvSource,
    reminder: SubscriptionReminder,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val currentLanguage = LocalAppLanguage.current
    val isRtl = isRtlLanguage(currentLanguage)
    val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val accentColor = if (reminder.isUrgent) AccentRed else Color(0xFFFBBF24)

    val titleText = when {
        reminder.daysRemaining < 0L -> strings.subExpiredTitle
        reminder.daysRemaining == 0L -> strings.subExpiresTodayTitle
        else -> String.format(Locale.US, strings.subDaysLeftTitleFormat, reminder.daysRemaining)
    }

    val bodyText = String.format(
        Locale.US,
        strings.subExpiryBodyFormat,
        source.name,
        source.expirationDate ?: ""
    )

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Slate900,
            shape = RoundedCornerShape(18.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (reminder.isUrgent) Icons.Default.EventBusy else Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = titleText,
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            },
            text = {
                Column {
                    Text(
                        text = bodyText,
                        color = Slate300,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = Slate950
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = strings.gotItButton,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
}
