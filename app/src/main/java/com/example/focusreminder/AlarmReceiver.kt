package com.example.focusreminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * 周期性闹钟兜底：即使 OPPO 等厂商冻结了进程内的 Handler 定时器，
 * 系统 AlarmManager（setAndAllowWhileIdle）仍可按期唤醒本接收器，触发一次检测。
 * 只要本接收器被触发，就说明检测链路在“活着”，同时写入心跳供 UI 判断是否被冻结。
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // 派发给无障碍服务执行一次检测并记录心跳
        val handled = MonitorAccessibilityService.onAlarmTick(context)
        if (handled) {
            Log.d(TAG, "AlarmManager 兜底触发，检测已执行")
        }
    }

    companion object {
        private const val TAG = "AlarmReceiver"
        /** 周期性闹钟的 Action */
        const val ACTION_ALARM =
            "com.example.focusreminder.ACTION_MONITOR_ALARM"
    }
}
