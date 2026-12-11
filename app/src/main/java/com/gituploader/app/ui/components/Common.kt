package com.gituploader.app.ui.components

import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.gituploader.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colors for CI states / diff lines that work in both light and dark themes. */
object StatusColors {
    val success = Color(0xFF2DA44E)
    val failure = Color(0xFFE5534B)
    val warning = Color(0xFFD29922)
    val running = Color(0xFFBF8700)
    val neutral = Color(0xFF8B949E)
    val addBg = Color(0x332DA44E)
    val delBg = Color(0x33E5534B)
    val hunkBg = Color(0x330969DA)
}

data class StatusStyle(val icon: ImageVector, val color: Color, val label: String)

fun statusStyle(status: String, conclusion: String?): StatusStyle = when {
    status == "queued" || status == "waiting" || status == "pending" ->
        StatusStyle(Icons.Default.Schedule, StatusColors.warning, "Queued")
    status == "in_progress" -> StatusStyle(Icons.Default.Sync, StatusColors.running, "Running")
    conclusion == "success" -> StatusStyle(Icons.Default.CheckCircle, StatusColors.success, "Success")
    conclusion == "failure" -> StatusStyle(Icons.Default.Error, StatusColors.failure, "Failed")
    conclusion == "timed_out" -> StatusStyle(Icons.Default.Error, StatusColors.failure, "Timed out")
    conclusion == "startup_failure" -> StatusStyle(Icons.Default.Error, StatusColors.failure, "Startup failure")
    conclusion == "cancelled" -> StatusStyle(Icons.Default.Cancel, StatusColors.neutral, "Cancelled")
    conclusion == "skipped" -> StatusStyle(Icons.Default.Remove, StatusColors.neutral, "Skipped")
    conclusion == "action_required" -> StatusStyle(Icons.Default.Error, StatusColors.warning, "Action required")
    conclusion == "neutral" -> StatusStyle(Icons.Default.Remove, StatusColors.neutral, "Neutral")
    status == "completed" -> StatusStyle(Icons.Default.Remove, StatusColors.neutral, conclusion ?: "Completed")
    else -> StatusStyle(Icons.Default.Schedule, StatusColors.neutral, status.ifBlank { "Unknown" })
}

@Composable
fun StatusIcon(status: String, conclusion: String?, size: Int = 22) {
    val style = remember(status, conclusion) { statusStyle(status, conclusion) }
    Icon(style.icon, contentDescription = style.label, tint = style.color, modifier = Modifier.size(size.dp))
}

@Composable
fun StatusPill(status: String, conclusion: String?) {
    val style = remember(status, conclusion) { statusStyle(status, conclusion) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(style.color.copy(alpha = 0.15f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Icon(style.icon, contentDescription = null, tint = style.color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(style.label, color = style.color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SmallBadge(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Circle with the first letter of [name] – a lightweight stand-in for an avatar. */
@Composable
fun InitialAvatar(name: String, size: Int = 28) {
    val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .size(size.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            letter,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold,
            fontSize = (size * 0.45f).sp
        )
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(24.dp)
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(vertical = 4.dp)
    )
}

@Composable
fun KeyValueRow(key: String, value: String, modifier: Modifier = Modifier, mono: Boolean = false) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            key,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) androidx.compose.ui.text.font.FontFamily.Monospace else null,
            modifier = Modifier.weight(1f, fill = true)
        )
    }
}

fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        // no browser installed – nothing sensible to do
    }
}

@Composable
fun rememberUrlOpener(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) { { url: String -> openUrl(context, url) } }
}

fun shareText(context: Context, subject: String, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, subject).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}


/** True while the on-screen keyboard is showing. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@androidx.compose.runtime.Composable
fun rememberImeVisible(): Boolean = androidx.compose.foundation.layout.WindowInsets.isImeVisible
