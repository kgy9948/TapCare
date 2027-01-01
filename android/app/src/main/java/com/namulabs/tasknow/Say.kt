package com.namulabs.tasknow

import android.content.Context
import android.content.res.Resources

/** 화면 글의 언어: 고른 언어 (자동이면 폰 언어 — 한국어가 아니면 영어). 언어를 바꾸면 화면을 다시 만든다 (Lang) */
object Say {
    @Volatile var ko = true
    fun init(c: Context) {
        ko = when (runCatching { Lang.get(c) }.getOrDefault("auto")) {
            "ko" -> true; "en" -> false
            else -> runCatching { Resources.getSystem().configuration.locales[0].language == "ko" }.getOrDefault(true)
        }
    }
}

fun tr(ko: String, en: String): String = if (Say.ko) ko else en
