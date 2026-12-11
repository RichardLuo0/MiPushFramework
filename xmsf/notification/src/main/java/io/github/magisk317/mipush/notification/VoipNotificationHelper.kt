package io.github.magisk317.mipush.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import io.github.magisk317.xposed.logging.XLog
import com.xiaomi.xmpush.thrift.PushMetaInfo
import io.github.magisk317.mipush.common.R as CommonR
import io.github.magisk317.mipush.xmsf.notification.R
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.xposed.logging.MagiskOtel

/**
 * Handles VoIP call notification styles.
 *
 * Based on stock xmsf 7.4.67-C `com.xiaomi.push.voip` package.
 * Detects stock VoIP style extras and builds a call-style notification.
 * Action buttons are added from stock `cust_btn_*` or normal `notification_style_button_*` extras.
 */
object VoipNotificationHelper {

    private const val TAG = "VoipNotificationHelper"
    private const val KEY_NOTIFICATION_STYLE_TYPE = "notification_style_type"
    private const val KEY_MESSAGE_BUSINESS_TYPE = "msg_busi_type"
    private const val KEY_VOIP_TYPE = "voip_type"
    private const val KEY_SEQUENCE = "sequence"
    private const val STYLE_TYPE_VOIP = "6"
    private const val BUSINESS_TYPE_VOIP = "voip"
    internal const val VOIP_TYPE_END = 0
    internal const val VOIP_TYPE_VOICE = 1
    internal const val VOIP_TYPE_VIDEO = 2

    /** Broadcast that dismisses the call surface. */
    const val ACTION_VOIP_CONTROL = "io.github.magisk317.mipush.action.VOIP_CONTROL"

    /**
     * No-op full-screen intent action. CallStyle is rejected by AOSP unless the notification
     * belongs to a foreground service/user-initiated job or declares a full-screen intent.
     * This action only exists to satisfy that check; it is delivered to [VoipControlReceiver]
     * and intentionally does nothing.
     */
    const val ACTION_CALLSTYLE_FSI_NOOP = "io.github.magisk317.mipush.action.CALLSTYLE_FSI_NOOP"
    const val EXTRA_TARGET_PACKAGE = "io.github.magisk317.mipush.extra.target_package"
    const val EXTRA_NOTIFICATION_ID = "io.github.magisk317.mipush.extra.notification_id"
    const val EXTRA_USER_ID = "io.github.magisk317.mipush.extra.user_id"
    private const val REQUEST_CODE_CANCEL = 0x564F4950
    private const val REQUEST_CODE_FSI_NOOP = 0x564F5349

    /** Marks a builder that already carries NotificationCompat.CallStyle actions. */
    const val EXTRA_CALL_STYLE_APPLIED = "xmsf.voip.call_style_applied"

    private val DECLINE_KEYWORDS = listOf(
        "挂断", "拒绝", "拒接", "结束通话", "hang up", "hangup", "decline", "end call",
    )

    private val ANSWER_KEYWORDS = listOf(
        "接听", "接通", "接起", "answer", "accept", "pick up", "pickup",
    )

    // Keep sequence state per Android user and package. A cloned package can legitimately reuse
    // the same sequence range as its owner; sharing the key would suppress a valid call there.
    private data class SequenceKey(
        val userId: Int,
        val packageName: String,
    )

    // Stock 7.4.67-C com.xiaomi.push.voip.b keeps one process-lifetime sequence per package in an
    // unbounded HashMap. The old 128-entry LRU could evict an active package and admit a stale call.
    private val sequenceCache = hashMapOf<SequenceKey, Long>()

    @JvmStatic
    fun isVoipNotification(metaInfo: PushMetaInfo?): Boolean {
        val extras = metaInfo?.extra ?: return false
        // Stock 7.4.67-C t$b.f selects the VoIP builder only from style type 6. The old
        // shared OR predicate also treated msg_busi_type=voip as a style selector.
        return hasVoipStyle(extras)
    }

    /** An incoming voice/video call, i.e. a VoIP style payload with a ringable call type. */
    @JvmStatic
    fun isIncomingCall(metaInfo: PushMetaInfo?): Boolean {
        val extras = metaInfo?.extra ?: return false
        return hasVoipStyle(extras) && voipType(extras) in VOIP_TYPE_VOICE..VOIP_TYPE_VIDEO
    }

    @JvmStatic
    fun isVoipEndEvent(metaInfo: PushMetaInfo?): Boolean {
        val extras = metaInfo?.extra ?: return false
        // Stock 7.4.67-C com.xiaomi.push.voip.b.g gates cancellation on the business
        // marker. The old shared predicate let a malformed style-only push cancel a call.
        // A missing voip_type is an informational VoIP message, not a terminal state: DingTalk
        // sends "call rejected on another device" as msg_busi_type=voip with no voip_type, and
        // treating that as an end event cancelled the ringing call notification instead of
        // showing the message. Only an explicit value that parses to the terminal type may stop
        // an active call.
        return isVoipBusiness(extras) &&
            extras.containsKey(KEY_VOIP_TYPE) &&
            voipType(extras) == VOIP_TYPE_END
    }

    @JvmStatic
    fun shouldDropStale(
        metaInfo: PushMetaInfo?,
        packageName: String,
        userId: Int = currentUserId(),
    ): Boolean {
        val extras = metaInfo?.extra ?: return false
        // Stock 7.4.67-C com.xiaomi.push.voip.b.i applies sequence ordering only to
        // msg_busi_type=voip. Style type 6 is independent notification presentation data.
        if (!isVoipBusiness(extras)) return false

        val sequence = sequence(extras)
        val key = SequenceKey(Utils.requireValidUserId(userId), packageName)
        synchronized(sequenceCache) {
            val previous = sequenceCache[key] ?: 0L
            if (previous > sequence) {
                XLog.tagged(TAG).d {
                    "drop stale VoIP notification user=${key.userId} pkg=$packageName sequence=$sequence previous=$previous"
                }
                MagiskOtel.event(
                    name = "push.event",
                    attributes = mapOf(
                        "result" to "skip",
                        "duration_ms" to "0",
                        "process" to "app",
                        "stage" to "voip_stale_drop",
                        "reason" to "stale_sequence",
                        "target_package" to packageName,
                        "user_id" to key.userId.toString(),
                    ),
                    statusOk = true,
                )
                return true
            }
            sequenceCache[key] = sequence
            return false
        }
    }

    @JvmStatic
    fun buildVoipNotification(
        context: Context,
        targetPackage: String,
        metaInfo: PushMetaInfo,
        notificationId: Int,
    ): NotificationCompat.Builder? {
        val extras = metaInfo.extra ?: return null
        val voipType = voipType(extras)
        // The payload click intent is a content intent (DingTalk's BokuiTransferActivity &
        // co.), so it must never become a full-screen intent. CallStyle still needs an FSI to
        // pass AOSP's foreground-service gate: applyCallStyle installs a dedicated no-op
        // broadcast that satisfies the check without launching the target app.
        val channelId = NotificationAvailabilityShellBridge.resolveChannelId(
            context,
            metaInfo,
            targetPackage,
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(CommonR.drawable.ic_notifications_black_24dp)
            .setContentTitle(metaInfo.title ?: "Incoming Call")
            .setContentText(SweetTagHandler.renderFtHtmlIfNeeded(metaInfo.description))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(false)

        val largeIcon = getLargeIcon(context, metaInfo)
        if (largeIcon != null) {
            builder.setLargeIcon(largeIcon)
        }

        if (isIncomingCall(metaInfo)) {
            applyCallStyle(
                context = context,
                builder = builder,
                metaInfo = metaInfo,
                targetPackage = targetPackage,
                notificationId = notificationId,
                largeIcon = largeIcon,
            )
        }

        val targetBundle = Bundle()
        buildVoipMetadata(extras, targetPackage).forEach(targetBundle::putString)
        builder.addExtras(targetBundle)

        XLog.tagged(TAG).d {
            "built VoIP notification type=$voipType pkg=$targetPackage id=$notificationId"
        }
        return builder
    }

    /**
     * Applies the native CallStyle call surface. The payload supplies the answer/decline
     * intents; if either is missing we keep the plain ongoing VoIP notification rather than
     * showing a dead button. The no-op full-screen intent satisfies AOSP's CallStyle gate
     * without launching the target app.
     */
    private fun applyCallStyle(
        context: Context,
        builder: NotificationCompat.Builder,
        metaInfo: PushMetaInfo,
        targetPackage: String,
        notificationId: Int,
        largeIcon: android.graphics.Bitmap?,
    ) {
        val extras = metaInfo.extra ?: return
        var declineIntent: PendingIntent? = null
        var answerIntent: PendingIntent? = null
        for (place in 1..3) {
            val title = MIPushNotificationIntentSupport.getStyleActionTitle(place, extras)
                ?.takeIf { it.isNotBlank() }
                ?: continue
            val pendingIntent = MIPushNotificationIntentSupport.getStylePendingIntent(
                context = context,
                pkgName = targetPackage,
                place = place,
                metaExtra = extras,
                notificationId = notificationId,
            ) ?: continue
            when {
                declineIntent == null && matchesAny(title, DECLINE_KEYWORDS) ->
                    declineIntent = pendingIntent
                answerIntent == null && matchesAny(title, ANSWER_KEYWORDS) ->
                    answerIntent = pendingIntent
            }
        }
        val decline = declineIntent
        val answer = answerIntent
        if (decline == null || answer == null) {
            XLog.tagged(TAG).d {
                "CallStyle skipped pkg=$targetPackage id=$notificationId " +
                    "decline=${decline != null} answer=${answer != null}"
            }
            return
        }

        val caller = Person.Builder()
            .setName(SweetTagHandler.renderFtHtmlIfNeeded(metaInfo.title ?: "Incoming Call"))
            .setImportant(true)
            .apply {
                if (largeIcon != null) {
                    setIcon(IconCompat.createWithBitmap(largeIcon))
                }
            }
            .build()
        builder.setStyle(
            NotificationCompat.CallStyle.forIncomingCall(
                caller,
                decline,
                answer,
            )
        )
        builder.setFullScreenIntent(buildNoopFullScreenIntent(context, notificationId), true)
        builder.extras.putBoolean(EXTRA_CALL_STYLE_APPLIED, true)
        XLog.tagged(TAG).d {
            "CallStyle applied pkg=$targetPackage id=$notificationId"
        }
    }

    private fun buildNoopFullScreenIntent(
        context: Context,
        notificationId: Int,
    ): PendingIntent {
        val intent = Intent(context, VoipControlReceiver::class.java).apply {
            action = ACTION_CALLSTYLE_FSI_NOOP
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId xor REQUEST_CODE_FSI_NOOP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Adds a local cancel action when the call surface has no decline button of its own.
     *
     * The call notification is ongoing, so it cannot be swiped away. CallStyle and the payload's
     * `cust_btn_*` buttons normally provide the answer/decline pair, but a payload button only
     * exists once its PendingIntent resolves. This inspects the actions that actually reached the
     * builder, so a title whose intent failed to parse still gets the fallback cancel.
     */
    @JvmStatic
    fun addCancelActionIfMissing(
        context: Context,
        builder: NotificationCompat.Builder,
        targetPackage: String,
        notificationId: Int,
    ) {
        val callStyleApplied = builder.extras.getBoolean(EXTRA_CALL_STYLE_APPLIED, false)
        val hasDeclineButton = callStyleApplied || builder.mActions.any { action ->
            val title = action.title?.toString().orEmpty()
            title.isNotBlank() && matchesAny(title, DECLINE_KEYWORDS)
        }
        if (hasDeclineButton) return
        builder.addAction(
            CommonR.drawable.ic_notifications_black_24dp,
            context.getString(R.string.voip_cancel_action),
            buildCancelPendingIntent(context, targetPackage, notificationId),
        )
    }

    /**
     * Broadcast that dismisses the call surface. It only removes the notification locally; the
     * payload's own buttons keep owning accept/reject.
     */
    private fun buildCancelPendingIntent(
        context: Context,
        targetPackage: String,
        notificationId: Int,
    ): PendingIntent {
        val intent = Intent(context, VoipControlReceiver::class.java).apply {
            action = ACTION_VOIP_CONTROL
            putExtra(EXTRA_TARGET_PACKAGE, targetPackage)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            putExtra(EXTRA_USER_ID, Utils.myUserId())
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId xor REQUEST_CODE_CANCEL,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun matchesAny(value: String, keywords: List<String>): Boolean =
        keywords.any { value.contains(it, ignoreCase = true) }

    private fun getLargeIcon(context: Context, metaInfo: PushMetaInfo): android.graphics.Bitmap? {
        val iconUri = metaInfo.extra?.get("large_icon") ?: return null
        return try {
            val uri = iconUri.toUri()
            context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun resetForTest() {
        synchronized(sequenceCache) {
            sequenceCache.clear()
        }
    }

    fun clearPackageState(packageName: String, userId: Int = currentUserId()) {
        val key = SequenceKey(Utils.requireValidUserId(userId), packageName)
        synchronized(sequenceCache) {
            sequenceCache.remove(key)
        }
    }

    private fun currentUserId(): Int = Utils.requireValidUserId(Utils.myUserId())

    internal fun hasVoipStyle(extras: Map<String, String>): Boolean {
        return extras[KEY_NOTIFICATION_STYLE_TYPE] == STYLE_TYPE_VOIP
    }

    internal fun isVoipBusiness(extras: Map<String, String>): Boolean {
        return extras[KEY_MESSAGE_BUSINESS_TYPE] == BUSINESS_TYPE_VOIP
    }

    internal fun voipType(extras: Map<String, String>): Int {
        // Stock 7.4.67-C parses voip_type as an integer with 0 as the fallback. The old
        // voice/video aliases accepted payloads that stock rejects and could change lifecycle.
        return extras[KEY_VOIP_TYPE]?.toIntOrNull() ?: VOIP_TYPE_END
    }

    internal fun buildVoipMetadata(
        extras: Map<String, String>,
        targetPackage: String,
    ): Map<String, String> = buildMap {
        put("target_package", targetPackage)
        put("miui.targetPkg", targetPackage)
        listOf(KEY_MESSAGE_BUSINESS_TYPE, KEY_VOIP_TYPE, "mipush_custom_extra").forEach { key ->
            extras[key]?.takeIf(String::isNotEmpty)?.let { value -> put(key, value) }
        }
    }

    private fun sequence(extras: Map<String, String>): Long {
        return extras[KEY_SEQUENCE]?.toLongOrNull() ?: 0L
    }
}
