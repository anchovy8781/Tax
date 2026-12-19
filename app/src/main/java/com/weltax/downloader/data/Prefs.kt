package com.weltax.downloader.data

import android.content.Context

/** 가벼운 설정. 민감한 정보는 저장하지 않는다. */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("weltax", Context.MODE_PRIVATE)

    var lastYtdlpUpdateMillis: Long
        get() = sp.getLong("ytdlp_updated", 0L)
        set(value) = sp.edit().putLong("ytdlp_updated", value).apply()

    /** "저작권을 지킨다" 확인을 한 번 하고 나면 다시 묻지 않는다. */
    var legalAccepted: Boolean
        get() = sp.getBoolean("legal_accepted", false)
        set(value) = sp.edit().putBoolean("legal_accepted", value).apply()

    var notificationPermissionAsked: Boolean
        get() = sp.getBoolean("notif_asked", false)
        set(value) = sp.edit().putBoolean("notif_asked", value).apply()
}
