package com.kraat.lostfilmnewtv.data.auth

import android.text.TextUtils
import com.kraat.lostfilmnewtv.AppStrings
import com.kraat.lostfilmnewtv.R

private val placeholder = Regex("""\{\{([a-z_]+)\}\}""")
private val phoneLoginStrings = mapOf(
    "language" to R.string.phone_login_language,
    "title" to R.string.phone_login_title,
    "email" to R.string.phone_login_email,
    "password" to R.string.phone_login_password,
    "captcha_alt" to R.string.phone_login_captcha_alt,
    "reload" to R.string.phone_login_reload,
    "captcha_code" to R.string.phone_login_captcha_code,
    "submit" to R.string.phone_login_submit,
    "http_note" to R.string.phone_login_http_note,
    "captcha_failed" to R.string.phone_login_captcha_failed,
    "ok" to R.string.phone_login_ok,
    "need_captcha" to R.string.phone_login_need_captcha,
    "wrong_captcha" to R.string.phone_login_wrong_captcha,
    "invalid" to R.string.phone_login_invalid,
    "network" to R.string.phone_login_network,
    "too_many" to R.string.phone_login_too_many,
    "failed" to R.string.phone_login_failed,
    "request_failed" to R.string.phone_login_request_failed,
    "qr_required" to R.string.phone_login_qr_required,
)

internal fun AppStrings.phoneLoginPage(): String {
    val template = rawText(R.raw.phone_login)
    return placeholder.replace(template) { match ->
        TextUtils.htmlEncode(this[phoneLoginStrings.getValue(match.groupValues[1])])
    }
}
