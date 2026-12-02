package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.module.extras.HitMarker;
import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.extras.TargetHUD;
import com.he.cheatclient.module.misc.Multiacc;
import com.he.cheatclient.module.render.HUD;
import com.he.cheatclient.module.render.PlayerESP;
import com.he.cheatclient.module.render.Tracers;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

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

        Tracers tracers = CheatClient.MODULES.get(Tracers.class);
        if (tracers != null && tracers.isEnabled()) {
            tracers.renderHud(context);
        }

        PlayerESP esp = CheatClient.MODULES.get(PlayerESP.class);
        if (esp != null && esp.isEnabled()) {
            esp.renderHud(context);
        }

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
        if (nametags != null && nametags.isEnabled()) {
            nametags.renderHud(context);
        }

        TargetHUD targetHud = CheatClient.MODULES.get(TargetHUD.class);
        if (targetHud != null && targetHud.isEnabled()) {
            targetHud.renderHud(context);
        }

        for (com.he.cheatclient.module.Module module : CheatClient.MODULES.all()) {
            if (module instanceof com.he.cheatclient.module.render.HudWidget widget && widget.isEnabled()) {
                widget.renderHud(context);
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

            if (hud.watermark.get()) {
                String text = "cheatclient";
                int width = UiFont.TAB.width(client.textRenderer, text) + 8;
                context.fill(2, 2, width, 14, 0xA0000000);
                context.fill(2, 2, 4, 14, color);
                UiFont.TAB.drawShadow(context, client.textRenderer, text, 6, 3, color);
            }

            if (hud.arrayList.get()) {
                List<Module> modules = CheatClient.MODULES.all().stream()
                        .filter(Module::isEnabled)
                        // HUD readouts draw themselves; listing them here only duplicates
                        // the overlay and covers the right-hand widgets.
                        .filter(module -> !(module instanceof com.he.cheatclient.module.render.HudWidget)
                                && !(module instanceof com.he.cheatclient.module.extras.TargetHUD)
                                && !(module instanceof com.he.cheatclient.module.render.HudStats)
                                && !(module instanceof HUD))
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

        HitMarker hitMarker = CheatClient.MODULES.get(HitMarker.class);
        if (hitMarker != null && hitMarker.isEnabled()) {
            hitMarker.renderHud(context);
        }
    }
}
