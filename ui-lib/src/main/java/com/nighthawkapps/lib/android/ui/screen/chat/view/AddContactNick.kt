package com.nighthawkapps.lib.android.ui.screen.chat.view

/**
 * Nick after the Add-contact card field changes.
 *
 * A parsed card nick fills a blank field and replaces the nick autofilled from
 * the previous card. A nick the user typed stays, even when it matches the
 * pasted card.
 */
internal fun nickAfterContactCardChange(
    currentNick: String,
    autofilledNick: String?,
    parsedCardNick: String?,
): String {
    val incoming = parsedCardNick?.trim().orEmpty()
    if (incoming.isEmpty()) {
        return currentNick
    }
    if (currentNick.isBlank() || currentNick == autofilledNick) {
        return incoming
    }
    return currentNick
}

/**
 * Autofill marker after [nickAfterContactCardChange] applies a parsed card nick.
 *
 * The marker is set only when the card nick actually filled a blank field or
 * replaced the previous autofill. A nick the user typed is not marked autofill
 * just because it equals the pasted card.
 */
internal fun autofilledNickAfterContactCardChange(
    previousNick: String,
    previousAutofill: String?,
    nextNick: String,
    parsedCardNick: String?,
): String? {
    val incoming = parsedCardNick?.trim().orEmpty()
    if (incoming.isEmpty()) {
        return previousAutofill
    }
    val cardFilledNick = previousNick.isBlank() || previousNick == previousAutofill
    return if (cardFilledNick && nextNick == incoming) incoming else previousAutofill
}
