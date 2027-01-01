package com.nighthawkapps.lib.android.ui.screen.chat

/**
 * Payment-notice Rescan must keep the user's UnifOMR v4 choice. Turning UnifOMR off is a
 * retrieval-mode change and belongs in Advanced settings, not in a silent rescan.
 */
internal object PaymentNoticeRescan {
    /**
     * UnifOMR v4 stays [currentlyEnabled] after a payment-notice rescan.
     */
    fun unifomrV4EnabledAfter(currentlyEnabled: Boolean): Boolean = currentlyEnabled
}
