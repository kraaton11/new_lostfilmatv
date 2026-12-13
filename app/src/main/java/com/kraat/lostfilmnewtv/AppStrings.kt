package com.kraat.lostfilmnewtv

import android.content.Context
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AppStrings @Inject constructor(@ApplicationContext private val context: Context) {
    operator fun get(@StringRes id: Int): String = context.getString(id)

    fun format(@StringRes id: Int, value: String): String = context.getString(id, value)

    fun rawText(@RawRes id: Int): String =
        context.resources.openRawResource(id).bufferedReader().use { it.readText() }
}
