package io.asqio.sdk.ui

import io.asqio.sdk.error.ApiErrorCode
import io.asqio.sdk.error.ApiErrorCode.Known
import io.asqio.sdk.error.AsqioError

/** 画面に出す文 */
internal val AsqioError.displayMessage: String
    get() = (this as? AsqioError.ApiError)?.code?.attachmentMessage
        ?: message
        ?: "予期しないエラーが発生しました"

/** 画像が原因で送れなかったときの文。ほかのエラーでは null */
private val ApiErrorCode.attachmentMessage: String?
    get() = when ((this as? ApiErrorCode.KnownCode)?.value) {
        Known.ATTACHMENTS_DISABLED -> "現在、画像は送信できません。画像を外して送信してください"
        Known.TOO_MANY_ATTACHMENTS,
        Known.ATTACHMENT_TOO_LARGE,
        Known.UNSUPPORTED_MEDIA_TYPE,
        Known.ATTACHMENT_INVALID,
        -> "送信できない画像があります。別の画像を選んでください"
        Known.TEMPORARILY_UNAVAILABLE -> "画像を送信できませんでした。しばらくしてからもう一度お試しください"
        else -> null
    }
