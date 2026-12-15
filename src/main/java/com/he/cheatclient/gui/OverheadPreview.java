package com.he.cheatclient.gui;

import com.he.cheatclient.module.extras.Nametags;
import com.he.cheatclient.module.render.PlayerESP;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;

import java.util.List;

/** Ephemeral controls and local sample data only. No player, module activation or config keys. */
final class OverheadPreview {
    private ItemPanel.Kind weapon = ItemPanel.Kind.SWORD;
    private List<ItemStack> six;
    boolean high = true;
    boolean names = true;

    ItemPanel.Kind weapon() { return weapon; }

    void select(ItemPanel.Kind kind) {
        if (kind != ItemPanel.Kind.ARMOR && kind != weapon) {
            weapon = kind;
            six = null;
        }
    }

    private Nameplate.Data sampleName(Nametags tags) {
        return !names ? null : new Nameplate.Data("Tulipeni", tags.prefix.get() ? "VIP" : null,
                tags.ping.get() ? 31 : null, tags.health.get() ? 20f : null,
                tags.distance.get() ? 3.7d : null, false);
    }

    void draw(DrawContext ctx, TextRenderer tr, OverheadEditorLayout.Box box, GuiMetrics g,
              PlayerESP esp, Nametags tags) {
        if (six == null) six = ItemPanel.sample(weapon);
        float scale = esp.itemHudScale.get().floatValue() / 100f;
        int inset = g.dp(6), top = box.y() + g.dp(22);
        int height = box.bottom() - top - inset;
        float old = UiFont.scale();
        ctx.enableScissor(box.x(), box.y(), box.right(), box.bottom());
        try {
            UiFont.setScale(1f);
            OverheadHud.drawSampleCentered(ctx, tr, box.cx(), top + height / 2, scale, six, esp.itemOptions(),
                    sampleName(tags), tags.plateOpacity.get().intValue(), box.x() + inset, box.right() - inset, height, high);
        } finally {
            UiFont.setScale(old);
            ctx.disableScissor();
        }
    }
}
