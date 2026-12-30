package com.qingyu.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.qingyu.app.MainActivity
import com.qingyu.app.R

class QingyuNotifier(private val context: Context) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "轻遇提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "新匹配与新消息的简洁提醒"
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun notifyNewMatch(peerNickname: String, conversationId: String) {
        show(
            id = conversationId.hashCode(),
            title = "你们互相喜欢了",
            body = "和「${peerNickname.ifBlank { "新朋友" }}」开始聊天吧"
        )
    }

    fun notifyNewMessage(peerNickname: String, preview: String, conversationId: String) {
        show(
            id = conversationId.hashCode(),
            title = peerNickname.ifBlank { "新消息" },
            body = preview.take(80).ifBlank { "发来一条新消息" }
        )
    }

    private fun show(id: Int, title: String, body: String) {
        ensureChannel()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "qingyu_gentle"
    }
}
