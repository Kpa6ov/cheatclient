package com.he.cheatclient.module.render;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.gui.HudStyle;
import com.he.cheatclient.gui.Theme;
import com.he.cheatclient.gui.UiFont;
import com.he.cheatclient.gui.crosshair.CrosshairEffects;
import com.he.cheatclient.gui.crosshair.CrosshairFrame;
import com.he.cheatclient.gui.crosshair.CrosshairImage;
import com.he.cheatclient.gui.crosshair.CrosshairRenderer;
import com.he.cheatclient.gui.crosshair.CrosshairSpacing;
import com.he.cheatclient.gui.crosshair.CrosshairSettings;
import com.he.cheatclient.gui.crosshair.CrosshairStore;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.util.Friends;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.debug.DebugHudEntries;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.util.Window;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Vec3d;

public final class Crosshair extends Module {
    private final CrosshairEffects effects = new CrosshairEffects();
    private CrosshairSpacing spacing = new CrosshairSpacing();

    public Crosshair() {
        super("Crosshair", "Настраиваемый прицел с предпросмотром, цветами цели и эффектами", Category.RENDER);
    }

    public static Crosshair active() {
        Crosshair module = CheatClient.MODULES == null ? null : CheatClient.MODULES.get(Crosshair.class);
        return module != null && module.isEnabled() ? module : null;
    }

    @Override public void onDisable() {
        effects.reset();
        spacing = new CrosshairSpacing();
    }

    private boolean eligible(MinecraftClient client) {
        return isEnabled() && client != null && client.world != null && client.player != null
                && client.currentScreen == null && client.getOverlay() == null && client.player.isAlive()
                && !client.options.hudHidden && client.options.getPerspective().isFirstPerson()
                && !client.player.isSpectator() && !client.player.isUsingSpyglass()
                && !client.debugHudEntryList.isEntryVisible(DebugHudEntries.THREE_DIMENSIONAL_CROSSHAIR);
    }

    public boolean replacesCharge() {
        return eligible(mc) && CrosshairStore.get().current().flag("charge");
    }

    public int vanillaOffset(int x, int y, int visibleHeight) {
        return eligible(mc) ? spacing.vanilla(x, y, visibleHeight) : 0;
    }

    public int indicatorOffset(MinecraftClient client) {
        if (!eligible(client)) return 0;
        // Match FullCharge.drawIndicator without modifying its threshold or rendering policy.
        UiFont font = UiFont.HUD_BOLD;
        int label = Math.max(font.width(client.textRenderer, "Готов"), font.width(client.textRenderer, "100%"));
        int width = 3 * (HudStyle.PADDING + 1) + 24 + label;
        Window window = client.getWindow();
        return spacing.pill((window.getScaledWidth() - width) / 2, window.getScaledHeight() / 2 + 22,
                width, HudStyle.HEIGHT);
    }

    public boolean draw(DrawContext context) {
        if (!eligible(mc)) return false;
        CrosshairStore store = CrosshairStore.get();
        CrosshairSettings s = store.current();
        long now = System.nanoTime();
        Entity target = mc.crosshairTarget instanceof EntityHitResult hit ? hit.getEntity() : null;
        boolean living = target instanceof LivingEntity && target != mc.player && target.isAlive();
        boolean friend = living && target instanceof PlayerEntity player
                && Friends.contains(player.getGameProfile().name());
        Vec3d velocity = mc.player.getVelocity();
        double motion = effects.movement(mc.player, velocity.horizontalLength(), s.number("speed"), now);
        CrosshairFrame frame = new CrosshairFrame(Theme.ACCENT, living, friend, motion,
                mc.player.getAttackCooldownProgress(0f), effects.hitAge(mc.player, s.flag("hit"), now), now / 1e6);
        Window window = mc.getWindow();
        int scale = window.getScaleFactor();
        double cx = CrosshairEffects.center(window.getFramebufferWidth(), scale);
        double cy = CrosshairEffects.center(window.getFramebufferHeight(), scale);
        CrosshairImage image = s.integer("shape") == 8 ? store.image(s) : null;
        spacing.begin(s, image, frame, cx, cy, window.getScaledHeight());
        CrosshairRenderer.draw(context, cx, cy, 1, s, frame, image);
        return true;
    }

    public void attempt(PlayerEntity player, Entity target) {
        if (eligible(mc) && player == mc.player && CrosshairStore.get().current().flag("hit")) {
            effects.attempt(player, target, System.nanoTime());
        }
    }

    public void damage(ClientPlayNetworkHandler handler, EntityDamageS2CPacket packet) {
        if (!eligible(mc) || mc.getNetworkHandler() != handler || !CrosshairStore.get().current().flag("hit")) return;
        int id = mc.player.getId();
        boolean direct = packet.sourceCauseId() == id && packet.sourceDirectId() == id
                && (packet.sourceType().matchesKey(DamageTypes.PLAYER_ATTACK)
                || packet.sourceType().matchesKey(DamageTypes.MACE_SMASH)
                || packet.sourceType().matchesKey(DamageTypes.SPEAR));
        effects.confirm(mc.player, mc.world.getEntityById(packet.entityId()), direct, System.nanoTime());
    }
}
