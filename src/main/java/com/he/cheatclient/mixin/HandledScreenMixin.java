package com.he.cheatclient.mixin;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.render.MediaPlayer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets the media player's transport buttons work while a container (the inventory,
 * a chest, ...) is open. The HUD is drawn behind such a screen, so the click has to be
 * claimed before vanilla turns it into a slot click.
 *
 * <p>The check runs at the HEAD of {@link HandledScreen#mouseClicked(Click, boolean)}: it
 * returns true only when the point is inside the media panel, in which case the click is
 * consumed and vanilla never sees it. A click outside the panel does not cancel
 * anything, so normal slot interaction is untouched.
 */
@Mixin(HandledScreen.class)
public class HandledScreenMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void cheatclient$mediaPlayerClick(Click click, boolean doubled,
                                              CallbackInfoReturnable<Boolean> info) {
        if (CheatClient.MODULES == null) {
            return;
        }
        MediaPlayer media = CheatClient.MODULES.get(MediaPlayer.class);
        if (media != null && media.handleClick(click.x(), click.y(), click.button())) {
            info.setReturnValue(true);
        }
    }
}
