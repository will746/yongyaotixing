package com.imm.yongyaotixing.sync

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context

object FamilySyncScheduler {
    const val JOB_ID = 4201

    // 升级时清理旧版本持久化的周期任务。
    fun cancelPeriodic(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB_ID)?.isPeriodic == true) scheduler.cancel(JOB_ID)
    }

    fun updateSchedule(context: Context, enabled: Boolean) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (!enabled) {
            scheduler.cancel(JOB_ID)
            return
        }
        if (scheduler.getPendingJob(JOB_ID) != null) return

        val component = ComponentName(context, FamilySyncJobService::class.java)
        val info = JobInfo.Builder(JOB_ID, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(30_000L)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(info) }
    }
}
