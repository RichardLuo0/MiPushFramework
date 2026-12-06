package io.github.magisk317.mipush.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.runtime.PushRuntime

/**
 * Dismisses the VoIP call surface when the user taps the fallback cancel action.
 *
 * The notification is ongoing by design, so it cannot be swiped away. This receiver only removes
 * it locally; the payload's own answer/decline buttons keep owning the call lifecycle.
 */
class VoipControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != VoipNotificationHelper.ACTION_VOIP_CONTROL) return
        val packageName = intent.getStringExtra(VoipNotificationHelper.EXTRA_TARGET_PACKAGE)
            ?.takeIf { it.isNotBlank() }
            ?: return
        val notificationId = intent.getIntExtra(VoipNotificationHelper.EXTRA_NOTIFICATION_ID, 0)
        val userId = intent.getIntExtra(VoipNotificationHelper.EXTRA_USER_ID, Utils.myUserId())
        runCatching {
            NotificationController.getNotificationManagerEx().cancel(packageName, null, notificationId, userId)
        }
        PushRuntime.observeNotificationEvent(
            packageName,
            "voip_notification_cancelled_by_user",
            "VoipControlReceiver",
        )
    }
}
