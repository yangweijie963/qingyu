package com.qingyu.app.util

/** Tracks the conversation currently open in the chat screen (for notification suppression). */
object ActiveChatTracker {
    @Volatile
    var openMatchId: String? = null
}
