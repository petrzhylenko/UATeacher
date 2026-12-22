package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.model.ChannelBindingResponse;
import ua.uateacher.contract.model.PairingCodeResponse;

/** Binding parents' Telegram chats with one-time pairing codes (S-18.1). */
public interface ChannelBindingService {
    PairingCodeResponse createPairingCode();

    List<ChannelBindingResponse> list();

    void revoke(UUID bindingId);

    /**
     * One incoming Telegram message, from the poller (no request context). Only private chats with a valid code or of a
     * verified parent get anything beyond a fixed reply (ARCH-05 TP1); nothing here reaches a model.
     */
    void onTelegramMessage(String chatId, String chatType, String fromUserId, String text);
}
