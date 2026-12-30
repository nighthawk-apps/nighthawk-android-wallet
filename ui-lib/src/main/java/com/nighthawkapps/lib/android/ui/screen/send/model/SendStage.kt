package com.nighthawkapps.lib.android.ui.screen.send.model

/**
 * Multi-step Nighthawk send wizard.
 * Amount → Recipient → Memo → Review → Sending → Success | Failed
 *
 * Rust [build_transfer] returns an opaque `nhTxEnv1` envelope (carrying the payment notice
 * and, when UnifOMR v4 is on, the clue and encrypted metadata). Pass those bytes unmodified
 * to [broadcast_transfer]; the UI does not offer a per-transfer scheme toggle.
 */
enum class SendStage {
    Amount,
    Recipient,
    Memo,
    Review,
    Sending,
    Failed,
    Success,
}
