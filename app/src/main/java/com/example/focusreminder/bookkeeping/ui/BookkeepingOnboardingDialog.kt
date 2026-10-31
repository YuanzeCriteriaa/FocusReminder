package com.example.focusreminder.bookkeeping.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.math.BigDecimal

@Composable
fun BookkeepingOnboardingDialog(
    state: BookkeepingUiState,
    viewModel: BookkeepingViewModel,
    onStartTransaction: () -> Unit,
    onDismiss: () -> Unit
) {
    var step by remember { mutableStateOf(0) }
    var budgetText by remember {
        mutableStateOf(
            if (state.totalBudgetCents > 0L) viewModel.formatMoney(state.totalBudgetCents) else ""
        )
    }
    var budgetError by remember { mutableStateOf(false) }

    val parsedBudgetCents: Long? = remember(budgetText) {
        budgetText.trim()
            .replace(',', '.')
            .toBigDecimalOrNull()
            ?.multiply(BigDecimal(100))
            ?.toLong()
            ?.takeIf { it > 0L }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.92f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    "${step + 1} / 3",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                when (step) {
                    0 -> {
                        Text(
                            "欢迎使用 FocusBook 记账",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "所有账单只保存在本机，不上传、不需要账号。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OnboardingBullet("已准备好 5 个常用账户和 18 个分类，可随时在右上角管理。")
                        OnboardingBullet("支持支出、收入、转账，以及月度预算和分类报表。")
                        OnboardingBullet("之后可以批量选择流水改分类或删除。")
                    }

                    1 -> {
                        Text(
                            "设置本月预算（可选）",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "留空或跳过则暂不设预算，之后可在「本月预算 > 设置」修改。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = budgetText,
                            onValueChange = {
                                budgetText = it
                                budgetError = false
                            },
                            label = { Text("本月总预算") },
                            prefix = { Text("¥") },
                            singleLine = true,
                            isError = budgetError,
                            supportingText = if (budgetError) {
                                { Text("请输入大于 0 的金额") }
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    else -> {
                        Text(
                            "准备就绪",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "现在记下第一笔，或者先浏览右上角的账户与分类管理。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "每日 21:00 会汇总当天支出与预算进度，可长按通知里的按钮快速记一笔。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step == 0) {
                        TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                            Text("跳过引导")
                        }
                    } else {
                        TextButton(
                            onClick = { step -= 1 },
                            modifier = Modifier.weight(1f)
                        ) { Text("上一步") }
                    }

                    if (step == 0) {
                        Button(
                            onClick = { step = 1 },
                            modifier = Modifier.weight(1f)
                        ) { Text("下一步") }
                    } else if (step == 1) {
                        Button(
                            onClick = {
                                if (budgetText.isNotBlank() && parsedBudgetCents == null) {
                                    budgetError = true
                                } else {
                                    parsedBudgetCents?.let {
                                        viewModel.saveBudgets(it, emptyMap())
                                    }
                                    step = 2
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("下一步") }
                    } else {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) { Text("完成") }
                        Button(
                            onClick = onStartTransaction,
                            modifier = Modifier.weight(1f)
                        ) { Text("记第一笔") }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingBullet(text: String) {
    Text(
        "· $text",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
