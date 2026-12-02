package com.he.cheatclient.mixin;

import com.he.cheatclient.module.extras.AntiSpam;
import com.he.cheatclient.module.extras.ChatFilter;
import com.he.cheatclient.module.extras.ChatTimestamp;
import com.he.cheatclient.multi.MultiSessionManager;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatHud.class)
public class ChatHudMixin {
    /** The prefixed line is added through the same method again; let that call through. */
    private static boolean formatting;

    /** A line that was already filtered/timestamped is being passed back to vanilla. */
    private static boolean bypass;

    /** Every chat line funnels through here, including game messages and player chat. */
    @Inject(method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At("HEAD"), cancellable = true)
    private void cheatclient$markServer(Text message, MessageSignatureData signature, MessageIndicator indicator,
                                        CallbackInfo info) {
        if (bypass) {
            return;
        }

        if (formatting) {
            // Multiacc re-added a prefixed background line. Filter and timestamp it,
            // but never let AntiSpam hide it: the original copy was already checked.
            Text processed = transform(message, true, (ChatHud) (Object) this);
            if (processed == null) {
                info.cancel();
                return;
            }
            if (processed != message) {
                info.cancel();
                addTransformed((ChatHud) (Object) this, processed, signature, indicator);
            }
            return;
        }

        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (manager != null) {
            String text = message.getString();
            Text prefix = manager.backgroundChatPrefix();
            if (prefix != null) {
                boolean sameServer = manager.backgroundOnSameServer();
                // The active account on the same server already showed this broadcast.
                if (sameServer && manager.duplicateChat(text, false)) {
                    info.cancel();
                    return;
                }
                info.cancel();
                formatting = true;
                try {
                    ((ChatHud) (Object) this).addMessage(prefix.copy().append(message));
                } finally {
                    formatting = false;
                }
                if (sameServer) {
                    manager.rememberChat(text, true);
                }
                return;
            }
            // The background account on this server may have shown it first.
            if (manager.duplicateChat(text, true)) {
                info.cancel();
                return;
            }
            manager.rememberChat(text, false);
        }

        // Duplicate detection sees the untouched server text; filtering and timestamps
        // only affect what is drawn.
        Text processed = transform(message, false, (ChatHud) (Object) this);
        if (processed == null) {
            info.cancel();
            return;
        }
        if (processed != message) {
            info.cancel();
            addTransformed((ChatHud) (Object) this, processed, signature, indicator);
        }
    }

    private static Text transform(Text message, boolean backgroundLine, ChatHud hud) {
        if (!backgroundLine) {
            String raw = message.getString();
            int repeat = AntiSpam.repeatIndex(raw);
            if (repeat > 0) {
                rewriteLast(hud, AntiSpam.baseText(raw), repeat);
                return null;
            }
        }
        Text filtered = ChatFilter.apply(message);
        if (filtered == null) {
            return null;
        }
        return ChatTimestamp.apply(filtered);
    }

    /** Rewrites the newest matching line so the history keeps one entry with a counter. */
    private static void rewriteLast(ChatHud hud, String base, int repeat) {
        // Touching chat internals from a tick can race vanilla's removal queue and
        // crash with an NPE, so the whole rewrite is defensive: on any doubt we skip.
        try {
            com.he.cheatclient.mixin.ChatHudAccessor accessor =
                    (com.he.cheatclient.mixin.ChatHudAccessor) hud;
            java.util.List<net.minecraft.client.gui.hud.ChatHudLine> messages = accessor.cheatclient$messages();
            if (messages == null || messages.isEmpty()) {
                return;
            }
            int index = -1;
            for (int i = 0; i < Math.min(messages.size(), 8); i++) {
                net.minecraft.client.gui.hud.ChatHudLine line = messages.get(i);
                if (line != null && line.content() != null
                        && AntiSpam.baseText(line.content().getString()).equals(base)) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                return;
            }
            net.minecraft.client.gui.hud.ChatHudLine line = messages.get(index);
            Text updated = line.content().copy().append(Text.literal(" (" + repeat + ")"));
            messages.set(index, new net.minecraft.client.gui.hud.ChatHudLine(
                    line.creationTick(), updated, line.signature(), line.indicator()));
        } catch (Throwable ignored) {
            // Chat keeps the original line; a missing counter is better than a crash.
        }
    }
    private static void addTransformed(ChatHud hud, Text message, MessageSignatureData signature,
                                       MessageIndicator indicator) {
        bypass = true;
        try {
            hud.addMessage(message, signature, indicator);
        } finally {
            bypass = false;
        }
    }
}
