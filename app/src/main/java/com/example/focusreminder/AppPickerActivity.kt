package com.example.focusreminder

import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.focusreminder.databinding.ActivityAppPickerBinding

/**
 * 最近使用应用选择器：基于「使用情况访问」权限读取最近使用过的应用，
 * 供用户选取要监控的应用。返回所选应用的包名与显示名称。
 */
class AppPickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppPickerBinding
    private val adapter = AppAdapter { pkg, label ->
        val result = Intent().putExtra(EXTRA_PACKAGE, pkg).putExtra(EXTRA_LABEL, label)
        setResult(RESULT_OK, result)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter

        adapter.submitList(loadRecentApps())
    }

    /** 读取最近使用过的应用，按最近使用时间倒序，最多取 30 个 */
    private fun loadRecentApps(): List<AppAdapter.AppInfo> {
        val usm = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        val begin = end - 7 * 24 * 60 * 60 * 1000L   // 最近 7 天
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, begin, end)
        val pm = packageManager

        return stats
            .asSequence()
            .filter { it.lastTimeUsed > 0 }
            .filterNot { it.packageName == packageName }   // 排除本应用
            .sortedByDescending { it.lastTimeUsed }         // 先按最近使用排序
            .distinctBy { it.packageName }
            .map { usage ->
                AppAdapter.AppInfo(
                    packageName = usage.packageName,
                    label = resolveLabel(usage.packageName)
                )
            }
            .take(30)
            .toList()
    }

    /** 尝试从多种途径读取应用显示名，失败则回退为包名 */
    private fun resolveLabel(pkg: String): String {
        val pm = packageManager
        // 途径1：应用信息
        try {
            val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))
            if (!label.isNullOrBlank()) return label.toString()
        } catch (_: Exception) { }
        // 途径2：通过启动入口解析
        try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(pkg)
            val info = pm.resolveActivity(intent, 0)
            val label = info?.loadLabel(pm)
            if (!label.isNullOrBlank()) return label.toString()
        } catch (_: Exception) { }
        // 回退：直接显示包名
        return pkg
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_package"
        const val EXTRA_LABEL = "extra_label"
    }
}
