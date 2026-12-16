package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.ModuleManager;
import com.he.cheatclient.module.combat.FullCharge;
import com.he.cheatclient.module.extras.HitMarker;
import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.module.render.Crosshair;
import com.he.cheatclient.module.render.HUD;
import com.he.cheatclient.module.render.PlayerESP;
import com.he.cheatclient.module.render.Tracers;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.joml.Matrix3x2fStack;

import java.util.Comparator;
import java.util.List;

public final class HudRenderer {
    private HudRenderer() {
    }

    public static void render(DrawContext context) {
        // While the layout editor is open it draws its own previews; live widgets
        // underneath would show two different numbers in the same place.
        if (HudEditor.isOpen()) {
            return;
        }
        UiFont.setScale(1f);
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.options.hudHidden) {
            return;
        }

        var clientChat = CheatClient.MODULES.get(com.he.cheatclient.module.extras.ClientChat.class);
        if (clientChat != null && clientChat.isEnabled()) {
            ClientChatNotifications.render(context, clientChat);
        }

        Tracers tracers = CheatClient.MODULES.get(Tracers.class);
        if (tracers != null && tracers.isEnabled()) {
            tracers.renderHud(context);
        }

        PlayerESP esp = CheatClient.MODULES.get(PlayerESP.class);
        Multiacc multiacc = CheatClient.MODULES.get(Multiacc.class);
        if (multiacc != null && multiacc.isEnabled()) {
            int y = 16;
            List<String> roster = multiacc.accounts.get();
            for (int index = 0; index < roster.size(); index++) {
                String name = roster.get(index);
                var session = multiacc.manager().find(name);
                boolean active = session != null && session == multiacc.manager().active();
                int color = multiacc.colorOf(session);
                String label = (index + 1) + " " + (session == null ? name : session.name) + (active ? " *" : "");
                UiFont.BODY.drawShadow(context, client.textRenderer, label, 4, y, color);
                y += 10;
            }
        }

        Nametags nametags = CheatClient.MODULES.get(Nametags.class);
        OverheadHud.renderWorld(context, client, esp, nametags);

        TargetHUD targetHud = CheatClient.MODULES.get(TargetHUD.class);
        if (targetHud != null && targetHud.isEnabled()) {
            targetHud.renderHud(context);
        }

        for (com.he.cheatclient.module.Module module : CheatClient.MODULES.all()) {
            if (module instanceof com.he.cheatclient.module.render.HudWidget widget && widget.isEnabled()) {
                renderWidget(context, widget);
            }
        }

        com.he.cheatclient.module.render.HudStats hudStats =
                CheatClient.MODULES.get(com.he.cheatclient.module.render.HudStats.class);
        if (hudStats != null && hudStats.isEnabled()) {
            hudStats.renderHud(context);
        }

        HUD hud = CheatClient.MODULES.get(HUD.class);
        if (hud != null && hud.isEnabled()) {
            int color = hud.color.get();
            int screenWidth = client.getWindow().getScaledWidth();

            if (hud.arrayList.get()) {
                List<Module> modules = CheatClient.MODULES.all().stream()
                        .filter(Module::isEnabled)
                        // HUD readouts draw themselves and are positioned in the HUD editor;
                        // listing them here only duplicates the overlay and covers the
                        // right-hand widgets. TargetHUD, HudStats and Nametags belong to
                        // the same visual group, so the shared filter keeps them out too.
                        .filter(module -> !ModuleManager.isHudElement(module))
                        .filter(module -> !(module instanceof HUD))
                        .sorted(Comparator.comparingInt((Module module) -> UiFont.BODY.width(client.textRenderer, module.name)).reversed())
                        .toList();

                int y = 4;
                for (Module module : modules) {
                    int textWidth = UiFont.BODY.width(client.textRenderer, module.name);
                    int x = screenWidth - textWidth - 4;
                    context.fill(x - 2, y - 1, screenWidth, y + 9, 0x50000000);
                    UiFont.BODY.drawShadow(context, client.textRenderer, module.name, x, y, color);
                    y += 10;
                }
            }
        }

        FullCharge fullCharge = CheatClient.MODULES.get(FullCharge.class);
        if (fullCharge != null && fullCharge.isEnabled() && fullCharge.showIndicator.get()) {
            Crosshair crosshair = CheatClient.MODULES.get(Crosshair.class);
            int offset = crosshair == null ? 0 : crosshair.indicatorOffset(client);
            if (offset == 0) {
                fullCharge.renderIndicator(context, client);
            } else {
                // Move only the separate readiness pill when it would intersect the custom ring.
                var matrices = context.getMatrices();
                matrices.pushMatrix();
                try {
                    matrices.translate(0, offset);
                    fullCharge.renderIndicator(context, client);
                } finally {
                    matrices.popMatrix();
                }
            }
        }

        HitMarker hitMarker = CheatClient.MODULES.get(HitMarker.class);
        if (hitMarker != null && hitMarker.isEnabled()) {
            hitMarker.renderHud(context);
        }
    }

    /**
     * Draws one HUD readout, applying the widget's editor scale around its top-left
     * corner: content drawn at {@code (x + dx, y + dy)} lands at
     * {@code (x + dx * scale, y + dy * scale)}, so the corner stays anchored and the
     * whole widget — pills, text, icons, item sprites — scales as one piece. A widget
     * at 100% (and a self-scaled widget such as MediaPlayer) is drawn exactly as
     * before, without touching the matrix stack.
     */
    private static void renderWidget(DrawContext context,
                                     com.he.cheatclient.module.render.HudWidget widget) {
        float scale = widget.renderScale();
        if (scale == 1.0f) {
            widget.renderHud(context);
            return;
        }
        int x = widget.screenX();
        int y = widget.screenY();
        Matrix3x2fStack matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.translate(x, y);
        matrices.scale(scale, scale);
        matrices.translate(-x, -y);
        widget.renderHud(context);
        matrices.popMatrix();
    }
}
