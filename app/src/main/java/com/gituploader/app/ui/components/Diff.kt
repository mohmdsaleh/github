package com.gituploader.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.gituploader.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gituploader.app.util.DiffLine
import com.gituploader.app.util.DiffType

/** Renders diff lines (used by the commit-review dialog). */
@Composable
fun DiffView(lines: List<DiffLine>, maxHeight: Int = 400) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight.dp)
            .verticalScroll(rememberScrollState())
    ) {
        lines.forEach { DiffLineRow(it) }
    }
}

@Composable
fun DiffLineRow(line: DiffLine) {
    val (bg, prefix) = when (line.type) {
        DiffType.ADD -> StatusColors.addBg to "+ "
        DiffType.DEL -> StatusColors.delBg to "- "
        DiffType.HUNK -> StatusColors.hunkBg to "  "
        DiffType.CONTEXT -> Color.Transparent to "  "
    }
    Ltr {
        Text(
            text = prefix + line.text,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 4.dp)
        )
    }
}
