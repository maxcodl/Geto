/*
 *
 *   Copyright 2023 Einstein Blanco
 *
 *   Licensed under the GNU General Public License v3.0 (the "License");
 *   you may not use this file except in compliance with the License.
 *   You may obtain a copy of the License at
 *
 *       https://www.gnu.org/licenses/gpl-3.0
 *
 *   Unless required by applicable law or agreed to in writing, software
 *   distributed under the License is distributed on an "AS IS" BASIS,
 *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *   See the License for the specific language governing permissions and
 *   limitations under the License.
 *
 */
package com.android.geto.platform.service

import android.app.Notification
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.android.geto.common.hasUsageAccess
import com.android.geto.domain.model.AppSettingsResult
import com.android.geto.domain.repository.UserDataRepository
import com.android.geto.domain.usecase.ApplyAppSettingsUseCase
import com.android.geto.domain.usecase.RevertAppSettingsUseCase
import com.android.geto.platform.R
import com.android.geto.platform.notificationmanager.AndroidNotificationManagerWrapper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val NOTIFICATION_ID = 2
private const val POLL_MS = 300L

/** Packages that may briefly cover a pinned app without meaning the user left it. */
private val IGNORED_PACKAGES = setOf("com.android.systemui")

/**
 * Watches which app is in front (via usage access) and applies a pinned app's
 * settings when it opens, then reverts them when the user leaves it.
 */
@AndroidEntryPoint
class AutoTriggerService : Service() {
    @Inject
    lateinit var userDataRepository: UserDataRepository

    @Inject
    lateinit var applyAppSettingsUseCase: ApplyAppSettingsUseCase

    @Inject
    lateinit var revertAppSettingsUseCase: RevertAppSettingsUseCase

    @Inject
    lateinit var notificationManagerWrapper: AndroidNotificationManagerWrapper

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var pinned: Set<String> = emptySet()

    /** Component name whose launch values are currently applied. */
    private var applied: String? = null

    override fun onCreate() {
        super.onCreate()

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(getString(R.string.auto_trigger_waiting)),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )

        scope.launch {
            userDataRepository.userData.map { it.pinnedComponentNames }.distinctUntilChanged()
                .collectLatest {
                    pinned = it
                    if (it.isEmpty()) stopSelf()
                }
        }

        scope.launch { watchForeground() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        applied?.let { componentName ->
            // Best effort: don't leave launch values on if we're being stopped.
            CoroutineScope(Dispatchers.Default).launch { revertAppSettingsUseCase(componentName) }
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun watchForeground() {
        val usageStatsManager = getSystemService(UsageStatsManager::class.java)
        val powerManager = getSystemService(PowerManager::class.java)
        val event = UsageEvents.Event()
        var since = System.currentTimeMillis()
        var foreground: String? = null

        while (scope.isActive) {
            delay(POLL_MS)

            if (!powerManager.isInteractive) continue

            val now = System.currentTimeMillis()
            val events = usageStatsManager.queryEvents(since, now)
            since = now

            var latest: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                @Suppress("DEPRECATION")
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    latest = event.packageName
                }
            }

            if (latest == null || latest == foreground || latest in IGNORED_PACKAGES) continue
            if (latest == packageName) continue

            foreground = latest
            onForeground(latest)
        }
    }

    private suspend fun onForeground(packageName: String) {
        val target = pinned.firstOrNull {
            ComponentName.unflattenFromString(it)?.packageName == packageName
        }

        val current = applied
        if (current != null && current != target) {
            revertAppSettingsUseCase(current)
            applied = null
            updateNotification(getString(R.string.auto_trigger_waiting))
        }

        if (target != null && applied == null) {
            if (applyAppSettingsUseCase(target) == AppSettingsResult.NoPermission) {
                updateNotification(getString(R.string.auto_trigger_no_permission))
                return
            }
            applied = target
            updateNotification(getString(R.string.auto_trigger_active, packageName))
        }
    }

    private fun updateNotification(text: String) {
        notificationManagerWrapper.notify(id = NOTIFICATION_ID, notification = notification(text))
    }

    private fun notification(text: String): Notification = NotificationCompat.Builder(
        this,
        AndroidNotificationManagerWrapper.NOTIFICATION_CHANNEL_ID,
    )
        .setSmallIcon(android.R.drawable.ic_menu_info_details)
        .setContentTitle(getString(R.string.auto_trigger))
        .setContentText(text)
        .setOngoing(true)
        .setSilent(true)
        .build()

    companion object {
        /** Starts the service when there are pinned apps and usage access is granted; stops it otherwise. */
        fun sync(context: Context, pinned: Set<String>) {
            val intent = Intent(context, AutoTriggerService::class.java)

            if (pinned.isNotEmpty() && context.hasUsageAccess()) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.stopService(intent)
            }
        }
    }
}
