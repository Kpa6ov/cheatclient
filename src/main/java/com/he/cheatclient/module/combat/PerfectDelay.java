package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;

/** Completes a manually started crossbow use. A timer or a charged item alone is never a cycle. */
public final class PerfectDelay extends Module {
    private static PerfectDelay instance;
    private ClientWorld world;
    private ClientPlayerEntity player;
    private int slot, pullTicks;
    private Hand syntheticEquipReset;
    private Hand hand;
    private ItemStack startingStack;
    private ItemStack signature;
    private boolean fresh, heldRepeat, ignoreCurrentHold;
    private final Cycle cycle = new Cycle();

    public PerfectDelay() {
        super("PerfectDelay", "Удерживайте использование: арбалет выстрелит один раз, когда сервер подтвердит заряд",
                Category.COMBAT);
        instance = this;
    }

    /** Separate possession of a fresh manual charge from consuming its one permitted shot. */
    static final class Cycle {
        boolean charging, spent;
        void arm() { if (!spent) charging = true; }
        boolean consume(boolean charged, boolean available) {
            if (!charging || !charged || !available) return false;
            charging = false;
            spent = true;
            return true;
        }
        void cancel() { charging = false; spent = false; }
    }

    private boolean live() {
        return mc != null && mc.world != null && mc.player != null && mc.interactionManager != null
                && mc.currentScreen == null && mc.getOverlay() == null && mc.isWindowFocused()
                && mc.player.isAlive() && !mc.player.isRemoved() && !mc.player.isSpectator()
                && !mc.player.isRiding();
    }

    private void forgetItems() {
        world = null;
        player = null;
        hand = null;
        startingStack = null;
        signature = null;
    }

    private void cancel() {
        fresh = false;
        syntheticEquipReset = null;
        ignoreCurrentHold = false;
        cycle.cancel();
        forgetItems();
    }

    @Override public void onEnable() {
        cancel();
        ignoreCurrentHold = mc != null && mc.options != null && mc.options.useKey.isPressed();
    }

    @Override public void onDisable() { cancel(); }

    public static void cancelCycle() {
        if (instance != null) instance.cancel();
    }

    public static void selectedSlotChanged(net.minecraft.entity.player.PlayerInventory inventory) {
        PerfectDelay m = instance;
        if (m != null && m.isEnabled() && m.mc.player != null && m.mc.player.getInventory() == inventory) m.cancel();
    }

    public static void keyReleased(KeyBinding key) {
        PerfectDelay m = instance;
        if (m != null && m.isEnabled() && m.mc.options != null && key == m.mc.options.useKey) m.cancel();
    }

    public static void keyPressed(KeyBinding key) {
        PerfectDelay m = instance;
        if (m != null && m.isEnabled() && m.mc.options != null && (key == m.mc.options.swapHandsKey || key == m.mc.options.dropKey)) m.cancel();
    }

    /** Surround ONLY the fresh press in handleInputEvents, never the held repeat nor an API use. */
    public static void freshPress() {
        PerfectDelay m = instance;
        if (m != null) m.fresh = m.isEnabled() && !m.ignoreCurrentHold && !m.cycle.spent
                && m.live() && m.mc.options.useKey.isPressed() && !m.mc.player.isUsingItem();
    }

    public static void afterFreshUse() {
        PerfectDelay m = instance;
        if (m == null || !m.fresh) return;
        m.fresh = false;
        if (!m.isEnabled() || !m.live() || !m.mc.options.useKey.isPressed()) return;
        var p = m.mc.player;
        if (!p.isUsingItem()) return;
        var h = p.getActiveHand();
        var stack = p.getStackInHand(h);
        if (!stack.isOf(Items.CROSSBOW) || p.getActiveItem() != stack || CrossbowItem.isCharged(stack)) return;
        m.world = m.mc.world;
        m.player = p;
        m.hand = h;
        m.slot = p.getInventory().getSelectedSlot();
        m.startingStack = stack;
        m.pullTicks = CrossbowItem.getPullTime(stack, p);
        m.signature = stack.copy();
        m.signature.remove(DataComponentTypes.CHARGED_PROJECTILES);
        m.cycle.arm();
    }

    /** Only consume the reset vanilla would emit for our synthetic CONSUME. No real block,
     * entity, offhand or successful crossbow animation is intercepted. */
    public static boolean vetoEquipReset(Hand hand) {
        PerfectDelay m = instance;
        if (m == null || m.syntheticEquipReset != hand) return false;
        m.syntheticEquipReset = null;
        return true;
    }

    public static void beginHeldRepeat() { if (instance != null) instance.heldRepeat = true; }
    public static void endHeldRepeat() { if (instance != null) instance.heldRepeat = false; }

    /** Vanilla may repeat doItemUse while held even after a shot or slot switch. Guard just
     * the crossbow's interactItem, after block/entity handling and all preceding hands.
     * Mirror its pass-through for dry/cooling crossbows so offhand use is untouched. */
    public static ActionResult heldCrossbowResult(PlayerEntity player, Hand hand) {
        PerfectDelay m = instance;
        if (m == null || !m.isEnabled() || (!m.heldRepeat && !m.cycle.spent) || player != m.mc.player) return null;
        ItemStack stack = player.getStackInHand(hand);
        if (!stack.isOf(Items.CROSSBOW)) return null;
        if (player.getItemCooldownManager().isCoolingDown(stack)
                || !CrossbowItem.isCharged(stack) && player.getProjectileType(stack).isEmpty()) return ActionResult.PASS;
        m.syntheticEquipReset = hand;
        return ActionResult.CONSUME;
    }

    public static void beforeUseInputs() {
        PerfectDelay m = instance;
        if (m != null && m.isEnabled()) m.poll();
    }

    @Override public void onTickStart() {
        if ((cycle.charging || cycle.spent || ignoreCurrentHold)
                && (!live() || !mc.options.useKey.isPressed())) cancel();
    }

    private void poll() {
        if (!mc.options.useKey.isPressed()) { cancel(); return; }
        if (!cycle.charging) return;
        if (!live() || mc.world != world || mc.player != player || !player.isUsingItem()
                || player.getActiveHand() != hand || player.getInventory().getSelectedSlot() != slot) {
            cancel(); return;
        }
        ItemStack now = player.getStackInHand(hand);
        boolean charged = now.isOf(Items.CROSSBOW) && CrossbowItem.isCharged(now);
        // Vanilla replaces the slot stack on server inventory synchronization. Allow only the
        // charge transition of this continuous use, never adopt a new uncharged stack.
        if (now != startingStack && !charged || player.getActiveItem() != startingStack && player.getActiveItem() != now) {
            cancel(); return;
        }
        if (!charged) return;
        // The protocol sends no persistent ItemStack identity. A premature synchronized
        // loaded lookalike cannot be the server's acknowledgement of this manual charge.
        // Never keep a suspicious replacement around until a timer happens to elapse.
        if (player.getItemUseTime() < pullTicks) { cancel(); return; }
        ItemStack comparable = now.copy();
        comparable.remove(DataComponentTypes.CHARGED_PROJECTILES);
        if (!ItemStack.areEqual(comparable, signature)) { cancel(); return; }
        if (!cycle.consume(true, !mc.interactionManager.isBreakingBlock()
                && !player.getItemCooldownManager().isCoolingDown(now))) return;
        var shooter = player;
        var usedHand = hand;
        forgetItems(); // consume first: reentrant callbacks or delayed confirmation cannot duplicate it
        mc.interactionManager.stopUsingItem(shooter);
        // Do not redirect a use if another handler replaced the item on release.
        if (mc.player != shooter || !live() || !cycle.spent || shooter.getStackInHand(usedHand) != now
                || !CrossbowItem.isCharged(now)) return;
        ActionResult result = mc.interactionManager.interactItem(shooter, usedHand);
        if (result instanceof ActionResult.Success success) {
            if (success.swingSource() == ActionResult.SwingSource.CLIENT) shooter.swingHand(usedHand);
            mc.gameRenderer.firstPersonRenderer.resetEquipProgress(usedHand);
        }
    }
}
