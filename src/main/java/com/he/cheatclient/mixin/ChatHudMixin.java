package com.he.cheatclient.mixin;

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

    /** Every chat line funnels through here, including game messages and player chat. */
    @Inject(method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At("HEAD"), cancellable = true)
    private void cheatclient$markServer(Text message, MessageSignatureData signature, MessageIndicator indicator,
                                        CallbackInfo info) {
        MultiSessionManager manager = MultiSessionManager.INSTANCE;
        if (formatting || manager == null) {
            return;
        }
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
}
