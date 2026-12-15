package com.he.cheatclient.gui;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.mixin.ScreenAccessor;
import com.he.cheatclient.module.extras.AutoReconnect;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.Map;
import java.util.WeakHashMap;

/** Manual retry and a separate automatic-countdown toggle. */
public final class AutoReconnectButton {
    private static final int W = 150;
    private static final int H = 20;
    private static final int GAP = 6;
    private static final Map<DisconnectedScreen, Buttons> BUTTONS = new WeakHashMap<>();

    private record Buttons(ButtonWidget automatic, ButtonWidget manual) {}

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
                buttons = new Buttons(automatic, manual);
                BUTTONS.put(failure, buttons);
                ((ScreenAccessor) screen).cheatclient$addDrawableChild(automatic);
                ((ScreenAccessor) screen).cheatclient$addDrawableChild(manual);
            }

            ButtonWidget back = null;
            int edge = 0;
            for (var element : screen.children()) {
                if (element instanceof ButtonWidget widget && widget != buttons.automatic() && widget != buttons.manual()) {
                    edge = Math.max(edge, widget.getY() + widget.getHeight());
                    if (back == null || widget.getY() >= back.getY()) back = widget;
                }
            }

            int buttonWidth = Math.max(1, Math.min(W, width - 8));
            int x = Math.max(4, Math.min((width - buttonWidth) / 2, width - buttonWidth - 4));
            int y = edge + GAP;
            boolean below = y + H * 2 + GAP <= height - 4;
            if (!below && y + H <= height - 4 && width >= 2 * 120 + GAP + 8) {
                buttonWidth = Math.min(buttonWidth, (width - GAP - 8) / 2);
                x = (width - buttonWidth * 2 - GAP) / 2;
                position(buttons.automatic(), x, y, buttonWidth, true);
                position(buttons.manual(), x + buttonWidth + GAP, y, buttonWidth, true);
            } else {
                if (!below) {
                    // Small windows: place alongside Back when possible instead of covering it.
                    int columnWidth = back == null ? 0 : (width - back.getWidth()) / 2 - GAP * 2;
                    if (columnWidth >= 120) {
                        buttonWidth = Math.min(buttonWidth, columnWidth);
                        x = back.getX() + back.getWidth() + GAP;
                        y = Math.max(4, Math.min(back.getY() - H - GAP, height - 4 - 2 * H - GAP));
                    }
                }
                boolean fits = y + H * 2 + GAP <= height - 4;
                position(buttons.automatic(), x, y, buttonWidth, fits);
                position(buttons.manual(), x, y + H + GAP, buttonWidth, fits);
            }
            refreshManual(module, failure, buttons.manual());

            Buttons live = buttons;
            ScreenEvents.afterTick(screen).register(ignored -> {
                live.automatic().setMessage(label(module));
                refreshManual(module, failure, live.manual());
            });
        });
    }

    private static void position(ButtonWidget button, int x, int y, int width, boolean visible) {
        button.setX(x);
        button.setY(y);
        button.setWidth(width);
        button.visible = visible;
    }

    private static void refreshManual(AutoReconnect module, DisconnectedScreen screen, ButtonWidget button) {
        boolean available = module.canReconnect(screen);
        if (button.active == available) return;
        button.active = available;
        button.setMessage(Text.literal(available ? "Переподключиться" : "Сервер недоступен для повтора"));
        button.setTooltip(available ? null : Tooltip.of(Text.literal("Начните новое подключение из списка серверов.")));
    }

    private static Text label(AutoReconnect module) {
        if (!module.isEnabled()) return Text.literal("AutoReconnect: выкл");
        int seconds = module.countdownSeconds();
        return Text.literal(seconds < 0 ? "AutoReconnect: вкл" : "AutoReconnect: " + seconds + "s");
    }
}
