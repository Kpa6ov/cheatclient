package com.he.cheatclient.mixin;

import com.he.cheatclient.command.CheatCommandCompletions;
import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ChatInputSuggestor;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.CompletableFuture;

/**
 * The chat screen sends "-..." messages locally, so the vanilla Brigadier
 * dispatcher has no suggestions for them. Replace the pending suggestions with
 * our own tree and open the normal suggestion window, which gives Tab cycling,
 * arrow navigation and mouse clicks for free.
 */
@Mixin(ChatInputSuggestor.class)
public abstract class ChatInputSuggestorMixin {
    @Shadow
    @Final
    private TextFieldWidget textField;

    @Shadow
    private CompletableFuture<Suggestions> pendingSuggestions;

    @Shadow
    private boolean windowActive;

    @Shadow
    boolean completingSuggestions;

    @Shadow
    @Final
    private boolean slashOptional;

    @Shadow
    public abstract void show(boolean narrateFirstSuggestion);

    @Inject(method = "refresh()V", at = @At("TAIL"))
    private void cheatclient$completeLocalCommands(CallbackInfo info) {
        // The command block screen also uses this class, but it always starts
        // its input with a slash and must keep vanilla suggestions.
        if (slashOptional) {
            return;
        }
        String text = textField.getText();
        if (!text.startsWith("-")) {
            return;
        }
        Suggestions suggestions = CheatCommandCompletions.suggest(text, textField.getCursor());
        if (suggestions == null) {
            return;
        }
        pendingSuggestions = CompletableFuture.completedFuture(suggestions);

        // While a completion is being applied the old window must survive so
        // Tab can continue cycling through the alternatives.
        if (windowActive && !completingSuggestions && !suggestions.isEmpty()
                && MinecraftClient.getInstance().options.getAutoSuggestions().getValue()) {
            show(false);
        }
    }
}
