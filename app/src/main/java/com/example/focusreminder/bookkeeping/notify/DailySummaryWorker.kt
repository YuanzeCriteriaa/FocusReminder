package com.example.focusreminder.bookkeeping.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.notification.NotificationIds
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class DailySummaryWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FocusBookApplication ?: return Result.success()
        val repository = app.container.bookkeepingRepository
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val transactions = repository.loadTransactions(start, end)
        val categories = repository.loadCategories().associateBy { it.id }
        val budgets = repository.loadBudgets()
        val expense = transactions.filter { it.type == "EXPENSE" }.sumOf { it.amountCents }
        val income = transactions.filter { it.type == "INCOME" }.sumOf { it.amountCents }
        val totalBudget = budgets.firstOrNull { it.scopeType == "TOTAL" }?.monthlyLimitCents ?: 0L
        val spentByCategory = transactions
            .filter { it.type == "EXPENSE" && it.categoryId != null }
            .groupBy { it.categoryId }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }

        val overspent = budgets
            .filter { it.scopeType == "CATEGORY" && it.categoryId != null }
            .mapNotNull { budget ->
                val spent = spentByCategory[budget.categoryId] ?: 0L
                if (budget.monthlyLimitCents > 0 && spent >= budget.monthlyLimitCents) {
                    val name = categories[budget.categoryId]?.name ?: "分类"
                    "$name（${(spent * 100 / budget.monthlyLimitCents)}%）"
                } else {
                    null
                }
            }

        val content = buildString {
            if (transactions.isEmpty()) {
                append("今天还没有记账，记一笔或导入账单。")
            } else {
                append("今日支出 ¥${money(expense)}，收入 ¥${money(income)}")
                if (totalBudget > 0) {
                    append("\n预算：¥${money(expense)} / ¥${money(totalBudget)}")
                    append("（${(expense * 100 / totalBudget)}%）")
                }
                if (overspent.isNotEmpty()) {
                    append("\n超支分类：")
                    append(overspent.joinToString("、"))
                }
            }
        }

        postNotification(app, content)
        return Result.success()
    }

    private fun postNotification(context: Context, content: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = CHANNEL_ID

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "每日汇总", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }

        val openIntent = Intent(context, ComposeShellActivity::class.java).apply {
            putExtra(ComposeShellActivity.EXTRA_ROUTE, "bookkeeping")
        }
        val contentPi = PendingIntent.getActivity(
            context,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val addPi = PendingIntent.getActivity(
            context,
            2,
            Intent(context, ComposeShellActivity::class.java).apply {
                putExtra(ComposeShellActivity.EXTRA_ROUTE, "bookkeeping")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val importPi = PendingIntent.getActivity(
            context,
            3,
            Intent(context, ComposeShellActivity::class.java).apply {
                putExtra(ComposeShellActivity.EXTRA_ROUTE, "bookkeeping")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("每日记账汇总")
            .setContentText(content)
            .setStyle(Notification.BigTextStyle().bigText(content))
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .addAction(
                Notification.Action.Builder(null as android.graphics.drawable.Icon?, "记一笔", addPi)
                    .build()
            )
            .addAction(
                Notification.Action.Builder(null as android.graphics.drawable.Icon?, "导入账单", importPi)
                    .build()
            )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val publicBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, channelId)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            val publicNotification = publicBuilder
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("每日记账汇总")
                .setContentText("解锁查看详情")
                .build()
            builder
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicNotification)
        }

        nm.notify(NotificationIds.DAILY_SUMMARY, builder.build())
    }

    private fun money(cents: Long): String =
        String.format(Locale.getDefault(), "%.2f", cents / 100.0)

    companion object {
        private const val CHANNEL_ID = "daily_summary"
    }
}
