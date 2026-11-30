package com.example.focusreminder.core.strongreminder

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 强提醒卡片底色色板（v2.9.14）：预设 8 色 + 「默认」块（null = 深色磨砂底 + 红倒计时）。
 * 颜色硬编码 hex——主题是 dynamicColor，取 MaterialTheme 会随壁纸漂移。
 */
@Composable
fun StrongColorPaletteRow(
    label: String,
    selectedHex: String?,
    onSelect: (String?) -> Unit
) {
    Text(label, style = MaterialTheme.typography.titleSmall)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 首块=「默认」（不选色）：深底白字红倒计时，Wakeup 同款
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(0xFF202124))
                .then(
                    if (selectedHex == null) {
                        Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    } else {
                        Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    }
                )
                .clickable { onSelect(null) }
        )
        StrongReminderConfig.PALETTE.forEach { hex ->
            val color = runCatching {
                Color(android.graphics.Color.parseColor(hex))
            }.getOrDefault(Color.Gray)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(
                        if (selectedHex.equals(hex, ignoreCase = true)) {
                            Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        } else {
                            Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        }
                    )
                    .clickable { onSelect(hex) }
            )
        }
    }
}
