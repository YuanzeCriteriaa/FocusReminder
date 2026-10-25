package com.example.focusreminder

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.focusreminder.databinding.ItemRuleBinding
import java.util.Locale

class RuleAdapter(
    private val context: Context,
    private var rules: List<Rule>,
    private val onRemoved: (Rule) -> Unit,
    private val onEdited: (Rule) -> Unit,
    /** 返回 0f..1f 的“进阈值”进度；超过阈值返回 >=1f。由调用方基于实时累计计算。 */
    private val progressOf: (Rule) -> Float
) : RecyclerView.Adapter<RuleAdapter.VH>() {

    class VH(val binding: ItemRuleBinding) : RecyclerView.ViewHolder(binding.root)

    @SuppressLint("NotifyDataSetChanged")
    fun submit(newRules: List<Rule>) {
        rules = newRules
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemRuleBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun getItemCount(): Int = rules.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val rule = rules[position]
        val b = holder.binding
        b.tvApp.text = rule.appLabel
        b.tvPackage.text = rule.packageName
        b.tvThreshold.text = "停留 " + formatDuration(rule.thresholdMillis) + " 后提醒"
        b.tvMessage.text = rule.message.ifBlank { "（未填写提醒内容）" }

        // 进阈值进度条：随累计实时增长；超过阈值则满格并变红表示“已超时、正在提醒”
        val progress = progressOf(rule)                 // 0f..>=1f（>=1 = 已超阈值）
        val clamped = progress.coerceIn(0f, 1f)         // 进度条本体夹到 0..1
        b.pbProgress.progress = (clamped * 1000).toInt()
        if (progress >= 1f) {
            b.pbProgress.progressTintList =
                android.content.res.ColorStateList.valueOf(Color.parseColor("#E53935")) // 红=已超时
            b.tvProgressText.text =
                "已超阈值（${formatDuration(rule.thresholdMillis)}）·提醒中"
        } else {
            b.pbProgress.progressTintList =
                android.content.res.ColorStateList.valueOf(Color.parseColor("#4CAF50")) // 绿=未超阈值
            b.tvProgressText.text =
                "累计 ${formatDuration((rule.thresholdMillis * progress).toLong())} / ${formatDuration(rule.thresholdMillis)}"
        }

        // 显示自定义通知按钮文字及其功能；全部留空则隐藏整块
        val desc = mutableListOf<String>()
        if (!rule.ackText.isNullOrBlank())
            desc += "${rule.ackText}：确认并停止提醒，关闭通知"
        if (!rule.closeText.isNullOrBlank())
            desc += "${rule.closeText}：确认并回到桌面，把应用切到后台"
        if (desc.isEmpty()) {
            b.tvButtons.visibility = View.GONE
        } else {
            b.tvButtons.visibility = View.VISIBLE
            b.tvButtons.text = desc.joinToString("\n")
        }

        b.btnEdit.setOnClickListener { onEdited(rule) }
        b.btnDelete.setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle("删除规则")
                .setMessage("确定删除对「${rule.appLabel}」的提醒规则吗？")
                .setPositiveButton("删除") { _, _ -> onRemoved(rule) }
                .setNegativeButton("取消", null)
                .show()
        }
    }

    companion object {
        /** 输出如 01:05:30 的倒计时格式（时:分:秒，两位数补零） */
        fun formatDuration(ms: Long): String {
            val totalSec = ms / 1000L
            val h = totalSec / 3600
            val m = (totalSec % 3600) / 60
            val s = totalSec % 60
            return String.format(Locale.getDefault(), "%02d:%02d:%02d", h, m, s)
        }
    }
}
