package com.he.cheatclient.module.render;

import com.he.cheatclient.gui.HudAnchor;
import com.he.cheatclient.gui.statistics.CenterData;
import com.he.cheatclient.module.render.FightHudLayout.Duel;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;
import com.he.cheatclient.setting.KeybindSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.statistics.Statistics;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

/** The HUD and the Center edit the same settings. Statistics alone attributes and counts hits. */
public final class FightTracker extends HudWidget implements Statistics.Listener {
    public final ModeSetting layout = add(new ModeSetting("Вид", "Versus", "Minimal", "Versus", "Detailed"));
    public final ModeSetting mode = add(new ModeSetting("Начало боя", "Гибрид", "Авто", "Гибрид", "Вручную"));
    public final NumberSetting timeout = add(new NumberSetting("Пауза, с", 30, 5, 90, 1));
    public final KeybindSetting recordBind = add(new KeybindSetting("Запись боя", GLFW.GLFW_KEY_UNKNOWN));
    public final BoolSetting notifyResult = add(new BoolSetting("Итог на 5 с", true));
    public final BoolSetting history = add(new BoolSetting("История боёв", true));
    public final BoolSetting[] rows = new BoolSetting[5];
    public final BoolSetting heads = add(new BoolSetting("Головы", true));
    public final BoolSetting names = add(new BoolSetting("Ники", true));
    public final BoolSetting time = add(new BoolSetting("Время", true));
    public final BoolSetting swapped = add(new BoolSetting("Поменять стороны", false));
    public final ColorSetting selfColor = add(new ColorSetting("Свой цвет", 0xff77bcff));
    public final ColorSetting opponentColor = add(new ColorSetting("Цвет соперника", 0xffff818a));
    public final ColorSetting totemColor = add(new ColorSetting("Цвет тотемов", 0xffffcf65));

    private final ModeSetting anchor = (ModeSetting) settings.get("HUD Anchor");
    private final FightTimer timer = new FightTimer(new FightTimer.Recorder() {
        public boolean recording() { return Statistics.recording(); }
        public boolean begin() { return Statistics.begin(); }
        public void end() { Statistics.end(); }
        public void timeout() { Statistics.timeout(); }
    });
    private final FightHudRenderer panel = new FightHudRenderer(this);
    private boolean notified;
    private String displayedId;
    private CenterData.Outcome displayedOutcome;

    public FightTracker() {
        super("Fight Tracker", "Записывает PvP-бой и сравнивает показатели с текущим соперником");
        for (int i = 0; i < rows.length; i++) {
            boolean first = i == 0;
            rows[i] = add(new BoolSetting(label(i), first || i == 1 || i == FightHudLayout.TOTEMS) {
                private boolean another() {
                    for (BoolSetting row : rows) if (row != null && row != this && row.get()) return true;
                    return false;
                }
                // Restore masks atomically in effect: a malformed empty profile shows the first row
                // in both the editor and HUD, without assuming any particular JSON key order.
                @Override public Boolean get() { return super.get() || (first && !another()); }
                @Override public com.google.gson.JsonElement toJson() { return new com.google.gson.JsonPrimitive(get()); }
                @Override public void toggle() { set(!get()); }
                @Override public void set(Boolean on) { if (on || !get() || another()) super.set(on); }
            });
        }
        recordBind.visibleWhen(() -> mode.index() != FightTimer.AUTO);
        timeout.visibleWhen(() -> mode.index() != FightTimer.MANUAL);
        heads.visibleWhen(() -> layout.index() != FightHudLayout.MINIMAL);
        names.visibleWhen(() -> layout.index() != FightHudLayout.MINIMAL);
        anchor.set(HudAnchor.BOTTOM_CENTER.label());
        appearance.opacity.set(92d);
        appearance.tint.set(0xff0f1018);
        Statistics.listen(this);
    }

    public static String label(int i) { return FightHudLayout.label(i); }
    private static long now() { return System.nanoTime() / 1_000_000L; }
    private int seconds() { return Math.clamp(timeout.get().intValue(), 5, 90); }

    public CenterData.Settings centerSettings() {
        return new CenterData.Settings(mode.index(), seconds(), notifyResult.get(), history.get());
    }

    public void centerSettings(CenterData.Settings value) {
        mode.set(mode.modes()[value.mode()]);
        timeout.set((double) value.timeout());
        notifyResult.set(value.notifyResult());
        if (!notifyResult.get()) dismissResult();
        history.set(value.history());
        Statistics.keepHistory(history.get());
    }

    public CenterData.Style centerStyle() {
        return new CenterData.Style(swapped.get(), selfColor.get(), opponentColor.get(), totemColor.get());
    }

    // Toggling the visible widget must neither stop the shared recording nor restart its clock.
    @Override public void onEnable() { Statistics.keepHistory(history.get()); }
    @Override public void onDisable() { dismissResult(); panel.display(Duel.EMPTY); }

    private void dismissResult() {
        if (notified) Notifications.dismiss("Бой:");
        notified = false;
    }

    @Override public void reset() {
        dismissResult();
        timer.reset();
        displayedId=null;
        panel.display(Duel.EMPTY);
    }

    @Override public void before(Statistics.Signal e) {
        Statistics.keepHistory(history.get());
        if (timer.before(now(), mode.index(), seconds(), e.kind()) && isEnabled()) dismissResult();
    }

    @Override public void after(Statistics.Signal e) {
        if (isEnabled() && Statistics.recording()) refresh();
    }

    private void refresh() {
        panel.display(Duel.read(Statistics.live(), false, Statistics::selfAgainst));
    }

    @Override public void ended(CenterData.Fight fight, String reason) {
        if (!isEnabled() || "context-change".equals(reason)) {
            reset();
            return;
        }
        if (!timer.finish(now(), fight.id())) return;
        displayedId=fight.id();
        displayedOutcome=fight.outcome();
        Duel result = Duel.read(fight, true, Statistics::selfAgainst);
        panel.display(result);
        if (notifyResult.get()) {
            Notifications.push("Бой: " + result.title(true) + " · " + FightHudLayout.clock(result.seconds()), FightTimer.RESULT_MS);
            notified = true;
        }
    }

    @Override public void clock() {
        // Statistics invokes the same timer whether the widget is drawn or hidden.
        Statistics.keepHistory(history.get());
        timer.advance(now(), mode.index(), seconds());
    }

    @Override public void revised(CenterData.Fight fight) {
        if(!isEnabled() || Statistics.recording() || !fight.id().equals(displayedId) || timer.summaryAlpha(now())==0)return;
        Duel result=Duel.read(fight,true,Statistics::revisedSide);
        panel.display(result);
        if(notified && displayedOutcome!=fight.outcome()) {
            long left=Math.round(FightTimer.RESULT_MS*timer.remaining(now(),mode.index(),seconds()));
            if(left>=1000 && notifyResult.get())
                Notifications.push("Бой: "+result.title(true)+" · "+FightHudLayout.clock(result.seconds()),left);
            else dismissResult();
        }
        displayedOutcome=fight.outcome();
    }

    @Override public void onTick() {
        long now = now();
        if (!notifyResult.get()) dismissResult();
        if (Statistics.recording()) refresh();
        else if (timer.summaryAlpha(now) == 0) panel.display(Duel.EMPTY);
    }

    /** ModuleManager supplies GLFW_PRESS edges only; never poll keys or record while typing. */
    public boolean recordKey(int key) {
        if (!isEnabled() || !recordBind.isBound() || key != recordBind.get() || mode.index() == FightTimer.AUTO
                || mc == null || mc.world == null || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.currentScreen != null || mc.getOverlay() != null) return false;
        Statistics.keepHistory(history.get());
        boolean consumed = timer.toggle(now(), mode.index(), seconds());
        if (Statistics.recording()) {
            dismissResult();
            refresh();
        }
        return consumed;
    }

    public int bottomReserve() {
        if (mc == null || mc.getWindow() == null || mc.player == null) return 88;
        var player = mc.player;
        return FightHudLayout.reserve(mc.getWindow().getScaledHeight(), Math.max(player.getHealth(), player.getMaxHealth()),
                player.getAbsorptionAmount(), player.getArmor() > 0, player.getAir() < player.getMaxAir(), player.hasVehicle());
    }

    int reserveForFit() { return anchor.is(HudAnchor.BOTTOM_CENTER.label()) ? bottomReserve() : 0; }

    @Override public int widgetWidth() { return panel.width(); }
    @Override public int widgetHeight() { return panel.height(); }

    @Override public void renderWidget(DrawContext context, boolean preview) {
        if (!preview && (!isEnabled() || mc.player == null || mc.options.hudHidden || mc.currentScreen != null)) return;
        long now = now();
        boolean live = isEnabled() && Statistics.recording();
        int alpha = live || preview ? 255 : timer.summaryAlpha(now);
        if (alpha > 0) panel.draw(context, alpha, live || timer.summaryAlpha(now) > 0
                ? timer.remaining(now, mode.index(), seconds()) : 0f);
    }
}
