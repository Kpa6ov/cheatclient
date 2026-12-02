package com.he.cheatclient.mixin;

import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** AntiSpam rewrites the last line in place, which needs the two private lists. */
@Mixin(ChatHud.class)
public interface ChatHudAccessor {
    @Accessor("messages")
    List<ChatHudLine> cheatclient$messages();

    @Accessor("visibleMessages")
    List<ChatHudLine.Visible> cheatclient$visibleMessages();
}
