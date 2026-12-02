package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.setting.TextSetting;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Hand;

/**
 * Spear dash helper. The lunge is a movement tool, and its cooldown is tied to the
 * spear; swinging a cheap item (apple, carrot) burns almost no time, so the spear
 * can lunge again right after. Pressing attack with the configured item makes this
 * module take the spear, lunge, and give the item back.
 */
public class SpearSwap extends Module {
    private static SpearSwap INSTANCE;
    private final TextSetting item = add(new TextSetting("Item", "minecraft:golden_carrot"));
    private final ModeSetting action = add(new ModeSetting("Action", "Both", "Both", "Attack", "Use"));
    private final BoolSetting airSwing = add(new BoolSetting("Air Swing", true));
    private final NumberSetting delay = add(new NumberSetting("Delay", 0, 0, 3, 1));
    private final BoolSetting restore = add(new BoolSetting("Restore Slot", true));
    private final NumberSetting restoreAfter = add(new NumberSetting("Restore After", 1, 1, 6, 1));
    private final BoolSetting diagnostics = add(new BoolSetting("Diagnostics", false));

    private int restoreSlot = -1;
    private int restoreTicks;
    private int pendingTicks = -1;
    private int useHoldTicks;
    private boolean running;

    public SpearSwap() {
        super("SpearSwap", "Рывок копьём через дешёвый предмет: свап, выпад, возврат", Category.COMBAT);
        INSTANCE = this;
    }

    @Override
    public void onTickStart() {
        if (mc.player == null || mc.world == null || mc.interactionManager == null || mc.currentScreen != null) {
            return;
        }
        if (useHoldTicks > 0 && --useHoldTicks == 0) {
            mc.options.useKey.setPressed(false);
        }
        if (restoreSlot >= 0 && --restoreTicks <= 0) {
            mc.player.getInventory().setSelectedSlot(restoreSlot);
            restoreSlot = -1;
        }
        if (pendingTicks >= 0 && --pendingTicks < 0) {
            perform();
            return;
        }
        // Triggering happens in onClick: the swap must land in the same tick as the click.

    }

    private void scheduleFromItem() {
        log("queue: item -> spear");
    }

    private void scheduleFromSpear() {
        log("queue: spear -> item -> spear");
    }

    /**
     * Left click arrives here before vanilla turns it into an attack, so the swap can
     * happen inside the same tick. One tick late is the difference between a lunge and
     * nothing, which is exactly why the old tick-based trigger never landed.
     */
    public static void onClick() {
        SpearSwap module = INSTANCE;
        if (module == null || !module.isEnabled() || module.running || module.restoreSlot >= 0) {
            return;
        }
        var client = net.minecraft.client.MinecraftClient.getInstance();
        if (client.player == null || client.world == null || client.interactionManager == null
                || client.currentScreen != null) {
            return;
        }
        if (!module.airSwing.get()
                && !(client.crosshairTarget instanceof net.minecraft.util.hit.EntityHitResult)) {
            return;
        }
        ItemStack held = client.player.getMainHandStack();
        boolean holdingSpear = !held.isEmpty() && held.isIn(ItemTags.SPEARS);
        if (!holdingSpear && !module.matchesTrigger(held)) {
            return;
        }
        if (module.delay.get().intValue() == 0) {
            module.perform();
        } else {
            module.pendingTicks = module.delay.get().intValue();
            module.log(holdingSpear ? "queue: spear -> item -> spear" : "queue: item -> spear");
        }
    }

    /** Executes the queued swap. */
    private void perform() {
        int spear = spearSlot();
        if (spear < 0) {
            log("skip: no spear in hotbar");
            return;
        }
        int current = mc.player.getInventory().getSelectedSlot();
        ItemStack held = mc.player.getMainHandStack();
        boolean holdingSpear = !held.isEmpty() && held.isIn(ItemTags.SPEARS);
        running = true;
        try {
            if (holdingSpear) {
                int cheap = cheapSlot();
                if (cheap < 0) {
                    log("skip: no cheap item");
                    return;
                }
                mc.player.getInventory().setSelectedSlot(cheap);
                mc.player.swingHand(Hand.MAIN_HAND);
            }
            mc.player.getInventory().setSelectedSlot(spear);
            lunge();
            if (restore.get()) {
                restoreSlot = current;
                restoreTicks = restoreAfter.get().intValue();
            }
        } finally {
            running = false;
        }
    }

    /** The spear action itself; "Both" because the server may take either packet. */
    private void lunge() {
        if (action.is("Attack") || action.is("Both")) {
            log("attack slot=" + mc.player.getInventory().getSelectedSlot()
                    + " cooldown=" + String.format(java.util.Locale.ROOT, "%.2f",
                    mc.player.getAttackCooldownProgress(0.5f)));
            mc.player.swingHand(Hand.MAIN_HAND);
        }
        if (action.is("Use") || action.is("Both")) {
            log("use slot=" + mc.player.getInventory().getSelectedSlot());
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            mc.options.useKey.setPressed(true);
            useHoldTicks = 2;
        }
    }

    private boolean matchesTrigger(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        String configured = item.get();
        if (configured == null || configured.isBlank()) {
            return true;
        }
        String id = Registries.ITEM.getId(stack.getItem()).toString();
        return id.equalsIgnoreCase(configured.trim());
    }

    /** Slot with the configured cheap item, or any non-spear stack as a fallback. */
    private int cheapSlot() {
        var inventory = mc.player.getInventory();
        int fallback = -1;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack.isEmpty() || stack.isIn(ItemTags.SPEARS)) {
                continue;
            }
            if (matchesTrigger(stack)) {
                return slot;
            }
            if (fallback < 0) {
                fallback = slot;
            }
        }
        return fallback;
    }

    private int spearSlot() {
        var inventory = mc.player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isEmpty() && stack.isIn(ItemTags.SPEARS)) {
                return slot;
            }
        }
        return -1;
    }

    private void log(String message) {
        if (diagnostics.get()) {
            com.he.cheatclient.CheatClient.LOGGER.info("[spear] " + message);
        }
    }

    @Override
    public void onDisable() {
        pendingTicks = -1;
        restoreSlot = -1;
        running = false;
        useHoldTicks = 0;
        if (mc.options != null) {
            mc.options.useKey.setPressed(false);
        }
    }
}
