package com.neo.downloader.android.service

import android.app.Service
import android.content.Intent
import android.util.Log
import androidx.core.app.ServiceCompat
import com.neo.downloader.android.util.NDMServiceNotificationManager
import com.neo.downloader.android.util.AndroidConstants
import com.neo.downloader.android.util.AndroidUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class DownloadSystemService : Service(), KoinComponent {
    val ndmServiceNotificationManager: NDMServiceNotificationManager by inject()
    override fun onCreate() {
        super.onCreate()
        _isServiceRunningFlow.value = true
        AndroidUi.boot()
        ndmServiceNotificationManager.initNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i("DownloadSystemService", "onStartCommand: at the beginning")
        val foregroundType = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            AndroidConstants.SERVICE_NOTIFICATION_ID,
            ndmServiceNotificationManager.createMainNotification(),
            foregroundType,
        )
        ndmServiceNotificationManager.startUpdatingNotifications()
        Log.i("DownloadSystemService", "onStartCommand: service goes to foreground")
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        ndmServiceNotificationManager.stopUpdatingNotifications()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        _isServiceRunningFlow.value = false
    }

    override fun onBind(intent: Intent?) = null

    companion object {
        private val _isServiceRunningFlow = MutableStateFlow(false)
        val isServiceRunningFlow = _isServiceRunningFlow.asStateFlow()
        fun isServiceRunning(): Boolean {
            return isServiceRunningFlow.value
        }

        suspend fun awaitStart() {
            if (isServiceRunning()) {
                return
            }
            isServiceRunningFlow.first { it }
        }
    }
}
