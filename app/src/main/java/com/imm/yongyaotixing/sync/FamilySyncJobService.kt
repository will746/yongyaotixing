package com.imm.yongyaotixing.sync

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Build
import com.imm.yongyaotixing.alarm.AlarmScheduler
import com.imm.yongyaotixing.data.repository.LocalStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FamilySyncJobService : JobService() {
    private var scope: CoroutineScope? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val appContext = applicationContext
        val currentScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = currentScope
        currentScope.launch {
            val storage = LocalStorage(appContext)
            val prefs = FamilySyncPreferences(appContext)
            val engine = FamilySyncEngine(
                storage = storage,
                stateStore = prefs,
                transport = HttpFamilySyncTransport(),
                deviceNameProvider = { "${Build.MANUFACTURER} ${Build.MODEL}".trim() },
                onRemoteConfigApplied = { slots, meds ->
                    AlarmScheduler.scheduleAll(
                        context = appContext,
                        medications = meds,
                        slotConfigs = slots,
                        reminderSettings = storage.getReminderSettings()
                    )
                    AlarmScheduler.refreshAllWidgets(appContext)
                }
            )
            // 离线写入的一次性补传。前台已上传时不再访问网络。
            val retry = synchronized(FamilySyncEngine.syncLock) {
                // 旧记录已经失效，交给 App 下次前台同步切换版本。
                prefs.needsUploadRetry() && engine.sync(forceNetwork = false).resetVersion == null &&
                    prefs.needsUploadRetry()
            }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        scope?.cancel()
        scope = null
        return true
    }
}
