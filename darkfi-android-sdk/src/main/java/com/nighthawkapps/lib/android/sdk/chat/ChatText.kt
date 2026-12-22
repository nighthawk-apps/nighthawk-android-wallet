package com.nighthawkapps.lib.android.sdk.chat

import android.content.Context
import androidx.annotation.StringRes
import com.nighthawkapps.lib.android.sdk.R

/** Everything the chat says by itself. The wording is a string resource, so it follows the app's language. */
enum class ChatText(
    @StringRes val resId: Int
) {
    STATUS_STARTING(R.string.chat_status_starting),
    STATUS_LOOKING_FOR_PEERS(R.string.chat_status_looking_for_peers),
    STATUS_SYNCING(R.string.chat_status_syncing),
    STATUS_SYNCING_MESSAGES(R.string.chat_status_syncing_messages),
    STATUS_LOADING_HISTORY(R.string.chat_status_loading_history),
    STATUS_FAILED(R.string.chat_status_failed),
    STATUS_DISCONNECTING(R.string.chat_status_disconnecting),
    STATUS_OFF(R.string.chat_status_off),
    STATUS_CONNECTING(R.string.chat_status_connecting),
    STATUS_WAITING_FOR_NYM(R.string.chat_status_waiting_for_nym),
    STATUS_WAITING_FOR_TOR(R.string.chat_status_waiting_for_tor),
    STATUS_NYM_NOT_CONNECTED(R.string.chat_status_nym_not_connected),
    STATUS_TOR_UNREACHABLE(R.string.chat_status_tor_unreachable),
    STATUS_EMULATOR_DIRECT(R.string.chat_status_emulator_direct),
    STATUS_NYM_FALLBACK(R.string.chat_status_nym_fallback),
    MESSAGE_NOT_SENT(R.string.chat_message_not_sent),
    CALL_OUTGOING_AUDIO(R.string.chat_call_outgoing_audio),
    CALL_OUTGOING_VIDEO(R.string.chat_call_outgoing_video),
    CALL_ACCEPTED_AUDIO(R.string.chat_call_accepted_audio),
    CALL_ACCEPTED_VIDEO(R.string.chat_call_accepted_video),
    CALL_INCOMING_AUDIO(R.string.nh_call_incoming_audio),
    CALL_INCOMING_VIDEO(R.string.nh_call_incoming_video),
    CALL_RINGING(R.string.chat_call_ringing),
    CALL_ANSWERED(R.string.chat_call_answered),
    CALL_DECLINED(R.string.chat_call_declined),
    CALL_ENDED(R.string.chat_call_ended),
    CALL_CONNECTION_LOST(R.string.chat_call_connection_lost),
    CALL_TAMPERED(R.string.chat_call_tampered),
    CALL_SETUP_FAILED(R.string.chat_call_setup_failed),
    CALL_MISSED_REASON(R.string.chat_call_missed_reason),
    CALL_MISSED_UPDATE_NEEDED(R.string.chat_call_missed_update_needed),
    CALL_RECONNECTING(R.string.chat_call_reconnecting),
    CALL_UNREACHABLE(R.string.chat_call_unreachable),
    CALL_CHAT_OFFLINE(R.string.chat_call_chat_offline),
    CALL_RELAY_MISSING(R.string.chat_call_relay_missing),
    CALL_RELAYED(R.string.chat_call_relayed),
    CALL_RELAY_PREFERRED(R.string.chat_call_relay_preferred),
    CALL_DIRECT(R.string.chat_call_direct),
    COMMAND_HELP_HEADER(R.string.chat_command_help_header),
    COMMAND_HELP_NICK(R.string.chat_command_help_nick),
    COMMAND_HELP_JOIN(R.string.chat_command_help_join),
    COMMAND_HELP_PART(R.string.chat_command_help_part),
    COMMAND_HELP_CLEAR(R.string.chat_command_help_clear),
    COMMAND_HELP_ME(R.string.chat_command_help_me),
    COMMAND_HELP_MSG(R.string.chat_command_help_msg),
    COMMAND_HELP_HELP(R.string.chat_command_help_help),
    COMMAND_UNKNOWN(R.string.chat_command_unknown),
    COMMAND_INVALID_NICK(R.string.chat_command_invalid_nick),
    COMMAND_USAGE_JOIN(R.string.chat_command_usage_join),
    COMMAND_USAGE_ME(R.string.chat_command_usage_me),
    COMMAND_USAGE_MSG(R.string.chat_command_usage_msg),
    NICK_CHANGED(R.string.chat_nick_changed),
    CHANNEL_JOINED(R.string.chat_channel_joined),
    CARD_NOT_A_CONTACT(R.string.chat_card_not_a_contact),
    CARD_SIGNATURE_INVALID(R.string.chat_card_signature_invalid),
    ;

    fun resolve(
        context: Context,
        arg: String? = null,
    ): String = if (arg == null) context.getString(resId) else context.getString(resId, arg)
}
