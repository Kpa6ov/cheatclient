package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.mixin.ScreenAccessor;
import com.he.cheatclient.module.extras.AutoReconnect;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.MultilineTextWidget;
import net.minecraft.client.gui.widget.ScrollableTextWidget;
import net.minecraft.client.gui.widget.TextWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/** Manual retry and a separate automatic-countdown toggle. */
public final class AutoReconnectButton {
    private static final int W = 150;
    private static final int H = 20;
    private static final int GAP = 6;
    private static final Map<DisconnectedScreen, Buttons> BUTTONS = new WeakHashMap<>();

    private record Buttons(ButtonWidget automatic, ButtonWidget manual, ScrollableTextWidget overflow) {}

    private AutoReconnectButton() {}

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof DisconnectedScreen failure)) return;
            AutoReconnect module = AutoReconnect.instance();
            if (module == null) return;

            Buttons old = BUTTONS.get(failure);
            // Fabric also emits AFTER_INIT on resize; Vanilla may keep the existing children.
            Buttons buttons = old;
            if (old == null || !screen.children().contains(old.automatic())) {
                // Both callbacks read the active screen, rather than holding a strong reference
                // to the WeakHashMap key or dispatching a click from a different screen.
                java.lang.ref.WeakReference<DisconnectedScreen> owner = new java.lang.ref.WeakReference<>(failure);
                ButtonWidget automatic = ButtonWidget.builder(label(module), widget -> {
                    if (owner.get() == null || client.currentScreen != owner.get()) return;
                    module.setEnabled(!module.isEnabled());
                    widget.setMessage(label(module));
                    if (CheatClient.CONFIG != null) CheatClient.CONFIG.save();
                }).dimensions(0, 0, W, H).build();
                ButtonWidget manual = ButtonWidget.builder(Text.literal("Переподключиться"), widget -> {
                    DisconnectedScreen active = owner.get();
                    if (active != null && !module.reconnectNow(active) && client.currentScreen == active) {
                        refreshManual(module, active, widget);
                    }
                }).dimensions(0, 0, W, H).build();
                buttons = new Buttons(automatic, manual, null);
                ((ScreenAccessor) screen).cheatclient$addDrawableChild(automatic);
                ((ScreenAccessor) screen).cheatclient$addDrawableChild(manual);
            }

            buttons = place(failure, buttons, width, height, client.textRenderer);
            BUTTONS.put(failure, buttons);
            refreshManual(module, failure, buttons.manual());

            Buttons live = buttons;
            ScreenEvents.afterTick(screen).register(ignored -> {
                live.automatic().setMessage(label(module));
                refreshManual(module, failure, live.manual());
            });
        });
    }

    /** Measure from the current width on every resize, not from stale vanilla grid positions. */
    private static Buttons place(DisconnectedScreen screen, Buttons buttons, int width, int height,
                                 TextRenderer textRenderer) {
        TextWidget title = null;
        MultilineTextWidget reason = null;
        var actions = new ArrayList<ButtonWidget>();
        for (var element : screen.children()) {
            if (element instanceof TextWidget label && title == null) title = label;
            if (element instanceof MultilineTextWidget body && reason == null) reason = body;
            // The vanilla grid has one Back action and up to two optional report actions.
            if (element instanceof ButtonWidget button && button != buttons.automatic() && button != buttons.manual()
                    && button.getWidth() == 200 && button.getHeight() == H && actions.size() < 3) {
                actions.add(button);
            }
        }
        int textWidth = Math.max(1, width - 50);
        if (reason != null) reason.setMaxWidth(textWidth);
        Layout layout = layout(width, height, title == null ? 0 : title.getHeight(),
                reason == null ? 0 : reason.getHeight(), actions.size());
        if (title != null) title.setPosition((width - title.getWidth()) / 2, layout.titleY());

        // Preserve the entire disconnect reason, including line breaks. Only long
        // reasons need a scroll viewport; never hide Retry to make room for an unbounded line count.
        ScrollableTextWidget overflow = buttons.overflow();
        if (overflow != null) overflow.visible = false;
        if (reason != null) {
            reason.visible = reason.getHeight() <= layout.reasonHeight();
            reason.setPosition((width - reason.getWidth()) / 2, layout.reasonY());
            if (!reason.visible) {
                if (overflow == null) {
                    overflow = new ScrollableTextWidget(0, 0, textWidth + 8, layout.reasonHeight(),
                            reason.getMessage(), textRenderer);
                    ((ScreenAccessor) screen).cheatclient$addDrawableChild(overflow);
                    buttons = new Buttons(buttons.automatic(), buttons.manual(), overflow);
                }
                overflow.setWidth(textWidth + 8);
                overflow.setHeight(layout.reasonHeight());
                overflow.setPosition((width - overflow.getWidth()) / 2, layout.reasonY());
                overflow.setScrollY(0);
                overflow.visible = true;
            }
        }
        int y = layout.actionsY();
        for (ButtonWidget button : actions) {
            button.setPosition((width - button.getWidth()) / 2, y);
            y += H + 4;
        }
        position(buttons.automatic(), layout.autoX(), layout.autoY(), layout.buttonWidth());
        position(buttons.manual(), layout.manualX(), layout.manualY(), layout.buttonWidth());
        return buttons;
    }

    record Layout(int titleY, int reasonY, int reasonHeight, int actionsY, int autoX, int autoY,
                  int manualX, int manualY, int buttonWidth) {}

    static Layout layout(int width, int height, int titleHeight, int reasonHeight, int actions) {
        // Vanilla 1.21.11: title/body margins 10, button margins 2. Keep the original center
        // when there is room, otherwise move the group up and put the two controls side by side.
        int header = 10 + titleHeight + 20;
        int nativeHeight = Math.max(0, actions * (H + 4) - 4);
        int body = header + reasonHeight + 12 + nativeHeight;
        boolean row = width >= 2 * 120 + GAP + 8 && (height + body - 2) / 2 + 2 * (GAP + H) > height - 4;
        int extra = (row ? 1 : 2) * (GAP + H);
        int usable = height - 4 - extra;
        int visible = Math.max(0, Math.min(reasonHeight, usable - header - 12 - nativeHeight));
        int bottom = header + visible + 12 + nativeHeight;
        int top = Math.max(0, Math.min((height - bottom - 2) / 2, usable - bottom));
        int buttonWidth = Math.max(1, Math.min(W, row ? (width - GAP - 8) / 2 : width - 8));
        int x = (width - (row ? buttonWidth * 2 + GAP : buttonWidth)) / 2;
        int y = top + bottom + GAP;
        return new Layout(top + 10, top + header, visible, top + header + visible + 12, x, y,
                row ? x + buttonWidth + GAP : x, row ? y : y + H + GAP, buttonWidth);
    }

    private static void position(ButtonWidget button, int x, int y, int width) {
        button.setPosition(x, y);
        button.setWidth(width);
        button.visible = true;
    }

    private static void refreshManual(AutoReconnect module, DisconnectedScreen screen, ButtonWidget button) {
        boolean available = module.canReconnect(screen);
        if (button.active == available) return;
        button.active = available;
        button.setMessage(Text.literal(available ? "Переподключиться" : "Нет адреса повтора"));
        button.setTooltip(available ? null : Tooltip.of(Text.literal("Нет подтверждённого адреса. Выберите сервер в списке или укажите его вручную.")));
    }

    private static Text label(AutoReconnect module) {
        if (!module.isEnabled()) return Text.literal("AutoReconnect: выкл");
        int seconds = module.countdownSeconds();
        return Text.literal(seconds < 0 ? "AutoReconnect: вкл" : "AutoReconnect: " + seconds + "s");
    }
}
