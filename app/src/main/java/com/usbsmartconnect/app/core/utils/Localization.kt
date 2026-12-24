package com.usbsmartconnect.app.core.utils

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat

/** AppCompat only localizes activities before Android 13; services and notifications need this. */
fun Context.localized(): Context = ContextCompat.getContextForLanguage(this)

/** Empty means "follow the system". */
fun currentLanguage(): String = AppCompatDelegate.getApplicationLocales()[0]?.language.orEmpty()
