package com.example

import android.service.notification.NotificationListenerService

class JarvisNotifications : NotificationListenerService() {
    companion object { var instance: JarvisNotifications? = null }
    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { instance = null }

    fun latest(): String = activeNotifications
        .sortedByDescending { it.postTime }
        .mapNotNull {
            val e = it.notification.extras
            val title = e.getCharSequence("android.title") ?: return@mapNotNull null
            "$title: ${e.getCharSequence("android.text") ?: ""}"
        }
        .take(5).joinToString(". ")
}
