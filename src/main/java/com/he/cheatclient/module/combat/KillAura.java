package com.he.cheatclient.module.combat;

import com.he.cheatclient.CheatClient;
import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ModeSetting;
import com.he.cheatclient.setting.NumberSetting;
import com.he.cheatclient.util.Friends;
import com.he.cheatclient.util.RotationUtil;
import com.he.cheatclient.util.SilentAim;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.MannequinEntity;
import net.minecraft.entity.mob.Angerable;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Aura tuned to Catlean's knobs: FOV targeting, manual priority, CPS timing and
 * the same target filter set. It never moves the camera; AimAssist owns aim.
 */
public class KillAura extends Module {
    /** Middle-click target: wins over every sort until it dies or leaves the radius. */
    private static LivingEntity forcedTarget;

    public static void setForcedTarget(LivingEntity entity) {
        if (INSTANCE != null) INSTANCE.observeOwner();
        forcedTarget = entity;
    }
    public static KillAura INSTANCE;

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final ModeSetting trigger = add(new ModeSetting("Trigger", "Auto", "Auto", "Click"));
    private final NumberSetting range = add(new NumberSetting("Range", 3.0, 2.0, 6.0, 0.01));
    private final BoolSetting ignoreWalls = add(new BoolSetting("Ignore Walls", true));
    private final NumberSetting fov = add(new NumberSetting("FOV", 180, 1, 180, 1));
    private final BoolSetting priorityManual = add(new BoolSetting("Priority Manual", true));
    private final BoolSetting oldDelay = add(new BoolSetting("Old Delay", false));
    private final NumberSetting minCps = add(new NumberSetting("Min CPS", 9, 1, 20, 1));
    private final NumberSetting maxCps = add(new NumberSetting("Max CPS", 11, 1, 20, 1));
    private final ModeSetting randomizeDelay = add(new ModeSetting("Randomize Delay", "Off", "Off", "Default", "Vulcan"));
    private final NumberSetting attackChance = add(new NumberSetting("Attack Chance", 100, 50, 100, 1));
    /**
     * How many ticks a ready hit may be held back waiting for a critical fall.
     * Unlimited waiting was the reason the aura looked slow: the player is rising
     * for most of a fight, so the attack waited instead of trading hits.
     */
    private final NumberSetting critWait = add(new NumberSetting("Crit Wait", 2, 0, 20, 1));
    private final BoolSetting shieldBreaker = add(new BoolSetting("Shield Breaker", true));
    private final BoolSetting pauseWhileEating = add(new BoolSetting("Pause While Eating", false));
    private final BoolSetting pauseInInventory = add(new BoolSetting("Pause In Inventory", true));
    private final BoolSetting pauseInCreative = add(new BoolSetting("Pause In Creative", false));
    private final ModeSetting whileShielding = add(new ModeSetting("While Shielding", "Unpress",
            "Pause", "Ignore", "Unpress", "Legit"));
    private final BoolSetting disableOnDeath = add(new BoolSetting("Disable On Death", false));
    private final ModeSetting sort = add(new ModeSetting("Sort", "FOV", "FOV", "Distance", "Health"));
    private final BoolSetting silentAim = add(new BoolSetting("Silent Aim", true));
    private final BoolSetting triggerLock = add(new BoolSetting("Trigger Lock", true));
    private final NumberSetting lockAngle = add(new NumberSetting("Lock Angle", 5, 1, 15, 1));
    private final BoolSetting diag = add(new BoolSetting("Diagnostics", true));
    private final BoolSetting players = add(new BoolSetting("Players", true));
    private final BoolSetting mobs = add(new BoolSetting("Mobs", true));
    private final BoolSetting animals = add(new BoolSetting("Animals", true));
    private final BoolSetting villagers = add(new BoolSetting("Villagers", true));
    private final BoolSetting hostiles = add(new BoolSetting("Hostiles", true));
    private final BoolSetting onlyAngryHostiles = add(new BoolSetting("Only Angry Hostiles", true));
    private final BoolSetting antibot = add(new BoolSetting("Antibot", true));
    private final BoolSetting ignoreInvisible = add(new BoolSetting("Ignore Invisible", false));
    private final BoolSetting ignoreNamed = add(new BoolSetting("Ignore Named", false));
    private final BoolSetting ignoreTeam = add(new BoolSetting("Ignore Team", false));
    private final BoolSetting ignoreCreative = add(new BoolSetting("Ignore Creative", true));
    private final BoolSetting ignoreNaked = add(new BoolSetting("Ignore Naked", false));
    private final BoolSetting ignoreVanished = add(new BoolSetting("Ignore Vanished", true));

    private LivingEntity target;
    private ClientPlayerEntity owner;
    private ClientWorld ownerWorld;
    private long clickClickedAt;
    private long lastAuraHit;
    /** Ring of recent hit intervals for the Aura HUD widget. */
    private static final long[] RECENT_GAPS = new long[20];
    private static int recentCount;
    private static int recentCursor;
    private static volatile long lastGapMs = -1L;
    private static volatile double lastSpoofError;
    /** Ticks the aura has been holding a hit back only to wait for a critical fall. */
    private int critWaitTicks;
    /** Player has been holding the target in a narrow cone long enough to own the aim. */
    private boolean triggerMode;
    private String lastScan = "-";
    private String lastSeen = "-";

    private int tickCounter;
    private int attackDelayTicks;
    private int attemptDelayTicks;
    private boolean cooldownExtraPending = true;
    private static boolean legacyMigrated;

    // Last look vanilla actually sent; MaceKiller raycasts from this value.
    private static volatile float sentYaw = Float.NaN;
    private static volatile float sentPitch;

    public static void onLookSent(float yaw, float pitch) {
        sentYaw = yaw;
        sentPitch = pitch;
    }

    public static float sentYaw() {
        return sentYaw;
    }

    public static float sentPitch() {
        return sentPitch;
    }

    /** Last hit interval in milliseconds, or -1 before the first hit. */
    public static long lastGapMs() {
        return lastGapMs;
    }

    /** Median of the last twenty hit intervals, or -1 with no samples yet. */
    public static long medianGapMs() {
        int count = recentCount;
        if (count == 0) {
            return -1L;
        }
        long[] sorted = java.util.Arrays.copyOf(RECENT_GAPS, count);
        java.util.Arrays.sort(sorted);
        return sorted[count / 2];
    }

    /** Spoof error at the moment of the last hit, in degrees. */
    public static double lastSpoofError() {
        return lastSpoofError;
    }

    private static void recordGap(long gap) {
        lastGapMs = gap;
        if (gap < 0) {
            return;
        }
        RECENT_GAPS[recentCursor] = gap;
        recentCursor = (recentCursor + 1) % RECENT_GAPS.length;
        if (recentCount < RECENT_GAPS.length) {
            recentCount++;
        }
    }

    public KillAura() {
        super("KillAura", "Attacks nearby entities", Category.COMBAT);
        INSTANCE = this;

        // Hide rows that have no effect in the selected mode.
        oldDelay.visibleWhen(() -> !trigger.is("Click"));
        minCps.visibleWhen(() -> !trigger.is("Click") && oldDelay.get());
        maxCps.visibleWhen(() -> !trigger.is("Click") && oldDelay.get());
        randomizeDelay.visibleWhen(() -> !trigger.is("Click") && !oldDelay.get());
        onlyAngryHostiles.visibleWhen(hostiles::get);
        antibot.visibleWhen(players::get);
        ignoreCreative.visibleWhen(players::get);
        ignoreNaked.visibleWhen(players::get);
    }

    /** Current selection; AimAssist uses the same entity instead of picking its own. */
    public LivingEntity currentTarget() {
        return mc != null && mc.player == owner && mc.world == ownerWorld ? target : null;
    }

    /** Invalidate before a real foreground transition; do not touch controls or send anything. */
    public static void worldChanged() {
        if (INSTANCE != null) {
            INSTANCE.clear();
            INSTANCE.owner = null;
            INSTANCE.ownerWorld = null;
        }
    }

    /** Screen changes can occur between ticks. Preserve the existing inventory exception. */
    public static void screenOpening(Screen screen) {
        if (INSTANCE != null && INSTANCE.pausesFor(screen)) INSTANCE.clear();
    }

    private boolean pausesFor(Screen screen) {
        return screen != null && !(screen instanceof InventoryScreen && !pauseInInventory.get());
    }

    private void observeOwner() {
        if (mc != null && (owner != mc.player || ownerWorld != mc.world)) {
            clear();
            owner = mc.player;
            ownerWorld = mc.world;
        }
    }

    @Override
    public void onEnable() {
        CheatClient.LOGGER.info("[aura] enabled");
        // The previous build used FOV 0 for crosshair-only targeting. The new
        // 1-180 slider clamps that legacy value to 1, which would disable the
        // aura; restore the wide default once.
        if (!legacyMigrated) {
            legacyMigrated = true;
            if (fov.get() <= 1.0) {
                fov.set(180.0);
            }
        }

        observeOwner();
        tickCounter = 0;
        attackDelayTicks = 0;
        attemptDelayTicks = 0;
        cooldownExtraPending = true;
    }

    /** Target selection and the click edge. The camera is never touched. */
    @Override
    public void onTickStart() {
        observeOwner();
        tickCounter++;

        if (disableOnDeath.get() && mc.player != null && !mc.player.isAlive()) {
            setEnabled(false);
            return;
        }
        if (!canRun()) {
            clear();
            return;
        }

        target = findTarget();
        updateTriggerLock();
        updateSilentAim();
        if (diag.get() && tickCounter % 20 == 0) {
            LivingEntity probe = target;
            CheatClient.LOGGER.info("[aura] tick target={} scan={} seen={} dist={} camAngle={} viewAngle={} "
                            + "spoofActive={} spoofErr={} trigger={} canAttack={} progress={} "
                            + "delayTicks={} extraPending={}",
                    probe == null ? "none" : probe.getName().getString(),
                    lastScan,
                    lastSeen,
                    probe == null ? "-" : String.format(Locale.ROOT, "%.2f", reachTo(probe)),
                    probe == null ? "-" : String.format(Locale.ROOT, "%.0f", angleTo(probe)),
                    probe == null ? "-" : String.format(Locale.ROOT, "%.0f", viewAngle(probe)),
                    SilentAim.active,
                    probe == null ? "-" : String.format(Locale.ROOT, "%.0f",
                            SilentAim.error(targetAngles(probe)[0], targetAngles(probe)[1])),
                    triggerMode,
                    probe == null ? "-" : (canAttack(probe) ? "yes" : "no"),
                    String.format(Locale.ROOT, "%.2f",
                            mc.player.getAttackCooldownProgress(0.5f)),
                    attemptDelayTicks,
                    cooldownExtraPending);
        }
        if (target == null) {
            return;
        }
        // Click mode attacks inside onClick(); only Auto schedules hits here.
        if (!trigger.is("Click")) {
            // Attack at tick start, like a vanilla click: the hit packet leaves before
            // this tick's movement packet, which is what both Vulcan Kill Aura (A) and
            // Grim's packet-order checks expect. An extra look packet right before the
            // hit makes Grim flag Post on every attack.
            attackIfReady();
        }
    }

    @Override
    public void onTick() {
    }

    @Override
    public void onDisable() {
        CheatClient.LOGGER.info("[aura] disabled (alive={})",
                mc.player != null && mc.player.isAlive());
        worldChanged();
    }

    /**
     * Called by the attack mixin when Click mode takes the vanilla click.
     *
     * <p>Click mode must land on the click itself: a click is the player's own
     * attack input, and delaying it to the next tick lost trades (and dropped one
     * click out of three at high CPS, because the tick-sampled {@code clickHeld}
     * gate stayed closed between fast clicks).
     *
     * @return true when the click was turned into an aura hit; false when there was
     *         nothing to hit, so the caller must let the vanilla click through.
     */
    public boolean onClick() {
        observeOwner();
        if (!canRun()) {
            clear();
            return false;
        }
        if (!trigger.is("Click")) {
            return false;
        }
        // A click is a fresh look: reselect here so the FOV test uses the
        // direction the player clicked with, not the one from tick start.
        target = findTarget();
        if (target == null || !canAttack(target)) {
            return false;
        }
        // Vanilla only requires the item's minimum charge for a click; waiting for
        // a full charge would silently swallow clicks during the cooldown.
        if (mc.player.isBelowMinimumAttackCharge(mc.player.getMainHandStack(), 0)) {
            return false;
        }
        if (ThreadLocalRandom.current().nextInt(100) >= attackChance.get()) {
            return false;
        }
        clickClickedAt = System.nanoTime();
        attack(target);
        return true;
    }

    /**
     * Click mode owns the click unless vanilla is mining: a block under the
     * crosshair stays the player's, everything else becomes the aura's hit.
     * An actual crosshair miss still reports a BlockHitResult with Type.MISS,
     * so the check must read the type, never the result class.
     */
    public boolean ownsClick() {
        observeOwner();
        if (!canRun()) {
            clear();
            return false;
        }
        if (!trigger.is("Click") || mc.currentScreen != null) {
            return false;
        }
        if (mc.crosshairTarget != null && mc.crosshairTarget.getType() == HitResult.Type.BLOCK) {
            return false;
        }
        LivingEntity entity = target;
        return entity != null && canAttack(entity);
    }

    private void clear() {
        SilentAim.clear();
        target = null;
        forcedTarget = null;
        triggerMode = false;
        critWaitTicks = 0;
        clickClickedAt = 0L;
        lastAuraHit = 0L;
        attackDelayTicks = 0;
        attemptDelayTicks = 0;
        cooldownExtraPending = true;
    }

    private boolean canRun() {
        if (mc.player == null || mc.world == null || mc.interactionManager == null) {
            return false;
        }
        if (mc.isPaused() || !mc.player.isAlive() || mc.player.isSpectator()) {
            return false;
        }
        // Staff in vanish or creative cannot damage players; spamming attacks there
        // is both useless and the loudest possible signal to the server's own plugin.
        if (pauseInCreative.get() && mc.player.isCreative()) {
            return false;
        }
        if (pausesFor(mc.currentScreen)) {
            return false;
        }
        if (pauseWhileEating.get() && mc.player.isUsingItem() && !mc.player.isBlocking()) {
            return false;
        }
        return !(mc.player.isBlocking() && whileShielding.is("Pause"));
    }

    private void attackIfReady() {
        LivingEntity entity = target;
        if (entity == null || !isValid(entity)) {
            return;
        }
        // Legit mace timing needs the last tick of the fall; a normal aura swing spends it early.
        if (MaceKiller.holdingMaceHit()) {
            return;
        }

        if (oldDelay.get()) {
            if (attackDelayTicks > 0 && --attackDelayTicks > 0) {
                return;
            }
            if (!canAttack(entity)) {
                return;
            }
            if (ThreadLocalRandom.current().nextInt(100) >= attackChance.get()) {
                attackDelayTicks = sampleOldDelayTicks();
                return;
            }
            attack(entity);
            attackDelayTicks = sampleOldDelayTicks();
            return;
        }

        float progress = mc.player.getAttackCooldownProgress(0.5f);
        if (attemptDelayTicks > 0) {
            attemptDelayTicks--;
            return;
        }
        if (progress < cooldownGate()) {
            cooldownExtraPending = true;
            return;
        }
        // Randomized cooldown attack timing is only meaningful on the modern
        // cooldown path; Old Delay schedules itself from CPS instead.
        if (cooldownExtraPending) {
            cooldownExtraPending = false;
            int extra = randomizeExtraTicks();
            if (extra > 0) {
                attemptDelayTicks = extra;
                return;
            }
        }
        if (!canAttack(entity)) {
            return;
        }
        if (ThreadLocalRandom.current().nextInt(100) >= attackChance.get()) {
            // The cooldown stays full until a real attack, so space retries out
            // instead of re-rolling the chance every single tick.
            attemptDelayTicks = 1 + ThreadLocalRandom.current().nextInt(3);
            return;
        }
        attack(entity);
    }

    private boolean canAttack(LivingEntity entity) {
        if (!isValid(entity) || serverReach(entity) > range.get()) {
            return false;
        }
        // Click is an explicit hit request; do not hold it back for a crit window.
        if (trigger.is("Auto") && Criticals.shouldWaitForFall(mc)) {
            if (critWaitTicks < critWait.get()) {
                critWaitTicks++;
                return false;
            }
            // Held long enough: a hit without a crit beats a missed hit.
        }
        if (!ignoreWalls.get() && !hasLineOfSight(entity)) {
            return false;
        }
        if (viewAngle(entity) > fov.get()) {
            return false;
        }
        // Trigger Lock: the player owns the aim, so the hit goes out immediately and
        // no spoofed rotation is generated for it.
        if (triggerMode) {
            return true;
        }
        // The server must already see the player facing the target when the hit packet
        // leaves. Requiring a still rotation here deadlocked the aura on moving
        // targets: the spoofed look moved every tick, so no hit ever qualified.
        if (silentAim.get() && SilentAim.active) {
            float[] angles = targetAngles(entity);
            if (SilentAim.error(angles[0], angles[1]) > SilentAim.ATTACK_TOLERANCE) {
                return false;
            }
        }
        // Legit shielding keeps attacking but waits for the player to lower the shield.
        if (mc.player.isBlocking() && whileShielding.is("Legit")) {
            return false;
        }
        // Aura never rotates the camera: it attacks whatever target its filters
        // selected. A click is an explicit request and works the same way.
        return true;
    }

    /** Catlean leaves a small slice of the cooldown unused unless randomized. */
    private float cooldownGate() {
        return switch (randomizeDelay.get()) {
            case "Default" -> 1.0f;
            case "Vulcan" -> 0.97f;
            default -> 0.93f;
        };
    }

    /**
     * Approximates Catlean's cooldown-path random delays: Default occasionally
     * adds a tick, Vulcan uses a 5-tick pattern plus state-dependent extras.
     */
    private int randomizeExtraTicks() {
        if (randomizeDelay.is("Default")) {
            return tickCounter % 8 == 3 ? 1 : 0;
        }
        if (randomizeDelay.is("Vulcan")) {
            int phase = tickCounter % 5;
            int extra = 0;
            if (phase == 1) {
                extra = 1;
            } else if (phase == 3) {
                extra = 2;
            }
            if (mc.player.isUsingItem()) {
                extra++;
            }
            if (mc.player.isOnGround() && phase == 4) {
                extra++;
            }
            if (!mc.player.isOnGround() && phase == 2) {
                extra = 0;
            }
            return Math.min(extra, 3);
        }
        return 0;
    }

    /**
     * Catlean old-delay timing: convert both CPS values to ticks, pick a random
     * interval in that range, then add a 0-3 tick sine jitter and clamp it.
     */
    private int sampleOldDelayTicks() {
        double fastCps = Math.max(1.0, Math.max(minCps.get(), maxCps.get()));
        double slowCps = Math.max(1.0, Math.min(minCps.get(), maxCps.get()));
        int shortest = Math.max(1, (int) Math.floor(20.0 / fastCps));
        int longest = Math.max(shortest, (int) Math.floor(20.0 / slowCps));

        int delay = shortest + ThreadLocalRandom.current().nextInt(longest - shortest + 1);
        int jitter = (int) (Math.sin(((System.currentTimeMillis() % 31743L) / 100.0) * Math.PI * 2.0) * 1.5 + 1.5);
        return MathHelper.clamp(delay + jitter, shortest, longest);
    }

    private void attack(LivingEntity entity) {
        long now = System.nanoTime();
        long gap = lastAuraHit == 0L ? -1L : (now - lastAuraHit) / 1_000_000L;
        CheatClient.LOGGER.info("[timing] aura cooldown={} since_prev={}ms since_click={}ms dist={} critWait={}",
                String.format(Locale.ROOT, "%.2f", mc.player.getAttackCooldownProgress(0.5f)),
                gap,
                clickClickedAt == 0L ? -1L : (now - clickClickedAt) / 1_000_000L,
                String.format(Locale.ROOT, "%.2f", reachTo(entity)),
                critWaitTicks);
        lastAuraHit = now;
        recordGap(gap);
        float[] hitAngles = targetAngles(entity);
        lastSpoofError = SilentAim.active ? SilentAim.error(hitAngles[0], hitAngles[1]) : 0.0;
        critWaitTicks = 0;
        boolean unpress = mc.player.isBlocking() && whileShielding.is("Unpress");
        if (unpress) {
            mc.interactionManager.stopUsingItem(mc.player);
        }

        int axe = shieldBreaker.get() && entity.isBlocking() ? findAxeSlot() : -1;
        if (axe < 0) {
            hit(entity);
        } else {
            int previous = mc.player.getInventory().getSelectedSlot();
            selectSlot(axe);
            hit(entity);
            selectSlot(previous);
        }

        cooldownExtraPending = true;
    }

    /**
     * Trigger Lock: the moment the target hitbox is under the crosshair, the aura
     * stops steering and only attacks — as if FOV were zero. It switches instantly,
     * with no hold timer: the whole point is that the player keeps their own aim
     * and the aura does not fight it. Move the crosshair off the target and the
     * aura takes the aim back.
     */
    private void updateTriggerLock() {
        if (!triggerLock.get() || target == null) {
            triggerMode = false;
            return;
        }
        boolean onCrosshair = mc.crosshairTarget instanceof EntityHitResult hit
                && hit.getEntity() == target;
        triggerMode = onCrosshair || angleTo(target) <= lockAngle.get();
    }

    /**
     * Aura never turns the camera; AimAssist owns that. The server-side look is
     * steered by SilentAim instead, inside the movement packet.
     */
    private void updateSilentAim() {
        if (!silentAim.get() || triggerMode) {
            SilentAim.clear();
            return;
        }
        float gcd = RotationUtil.gcd();
        if (target == null) {
            SilentAim.release(mc.player.getYaw(), mc.player.getPitch(), gcd);
            return;
        }
        float[] angles = targetAngles(target);
        SilentAim.follow(angles[0], angles[1], mc.player.getYaw(), mc.player.getPitch(), gcd);
    }

    /**
     * Aim at the centre of the hitbox, never at the intersection with the current
     * look. AimUtil would return a point on the player's own ray when the target
     * is close, so the spoofed look never moved and the hit left with the old
     * angle — which is exactly what Vulcan Aim (Y) measures as "diff".
     */
    private float[] targetAngles(LivingEntity entity) {
        return RotationUtil.angles(mc.player.getEyePos(), entity.getBoundingBox().getCenter());
    }

    /** Vanilla order is interaction packet, then arm swing. */
    private void hit(LivingEntity entity) {
        Criticals.onAttack(true);
        if (diag.get()) {
            float[] angles = targetAngles(entity);
            CheatClient.LOGGER.info("[aura] {} dist={} angle={} spoofActive={} spoofErr={} "
                            + "cam={}/{} spoof={}/{} gcd={} rewritten={} los={} walls={}",
                    entity.getName().getString(),
                    String.format(Locale.ROOT, "%.2f", reachTo(entity)),
                    String.format(Locale.ROOT, "%.0f", angleTo(entity)),
                    SilentAim.active,
                    String.format(Locale.ROOT, "%.0f", SilentAim.error(angles[0], angles[1])),
                    String.format(Locale.ROOT, "%.0f", mc.player.getYaw()),
                    String.format(Locale.ROOT, "%.0f", mc.player.getPitch()),
                    String.format(Locale.ROOT, "%.1f", SilentAim.yaw),
                    String.format(Locale.ROOT, "%.1f", SilentAim.pitch),
                    String.format(Locale.ROOT, "%.3f", RotationUtil.gcd()),
                    SilentAim.rewritten,
                    hasLineOfSight(entity), ignoreWalls.get());
        }
        mc.interactionManager.attackEntity(mc.player, entity);
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    /** An axe in the hotbar disables the target's shield for a few seconds. */
    private int findAxeSlot() {
        PlayerInventory inventory = mc.player.getInventory();
        for (int slot = 0; slot < PlayerInventory.getHotbarSize(); slot++) {
            if (Registries.ITEM.getId(inventory.getStack(slot).getItem()).getPath().endsWith("_axe")) {
                return slot;
            }
        }
        return -1;
    }

    /** Only the inventory slot: the attack packet syncs it, a manual packet duplicates it. */
    private void selectSlot(int slot) {
        mc.player.getInventory().setSelectedSlot(slot);
    }

    private boolean hasLineOfSight(LivingEntity entity) {
        Vec3d eye = mc.player.getEyePos();
        return mc.world.raycast(new RaycastContext(eye, entity.getBoundingBox().getCenter(),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player))
                .getType() == HitResult.Type.MISS;
    }

    private double reachTo(LivingEntity entity) {
        Box box = entity.getBoundingBox();
        Vec3d eye = mc.player.getEyePos();
        double dx = Math.max(box.minX - eye.x, Math.max(0.0, eye.x - box.maxX));
        double dy = Math.max(box.minY - eye.y, Math.max(0.0, eye.y - box.maxY));
        double dz = Math.max(box.minZ - eye.z, Math.max(0.0, eye.z - box.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * The reach the server will measure when the hit is processed. The client sees a
     * tracked entity about one tick behind the server and the hit is handled on the
     * next tick, so two ticks of relative movement count. Velocity alone is useless
     * here: tracked mobs keep a zero client-side velocity, so the step comes from the
     * position delta of the last tick.
     */
    private double serverReach(LivingEntity entity) {
        Vec3d delta = entity.getBoundingBox().getCenter().subtract(mc.player.getEyePos());
        double length = delta.length();
        if (length < 1.0E-6) {
            return reachTo(entity);
        }
        Vec3d direction = delta.multiply(1.0 / length);
        // Server positions are older than what the client renders: our own position
        // is the last packet sent, and the target is interpolated a tick behind. So
        // moving toward the target makes the server measure farther, and so does a
        // target that runs away. Closing speed counts, opening speed does not.
        double targetAway = Math.max(0.0, tickStep(entity).dotProduct(direction));
        double selfAway = Math.max(0.0, tickStep(mc.player).dotProduct(direction));
        return reachTo(entity) + targetAway * 2.0 + selfAway;
    }

    private static Vec3d tickStep(Entity entity) {
        return new Vec3d(entity.getX() - entity.lastX, entity.getY() - entity.lastY,
                entity.getZ() - entity.lastZ);
    }

    /** Manual priority: a valid entity under the crosshair wins over sorting. */
    private LivingEntity findTarget() {
        double reach = range.get();
        // FOV applies to the camera, for every target. Silent aim only fixes the
        // angle the server sees; it must not widen what the player can reach.
        double view = fov.get();

        if (priorityManual.get() && mc.crosshairTarget instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity manual
                && isValid(manual) && serverReach(manual) <= reach && viewAngle(manual) <= view
                && (ignoreWalls.get() || hasLineOfSight(manual))) {
            return manual;
        }

        // Middle-click target beats sorting while it is alive and in reach.
        if (forcedTarget != null) {
            if (!isValid(forcedTarget) || serverReach(forcedTarget) > reach) {
                forcedTarget = null;
            } else {
                return forcedTarget;
            }
        }

        Box area = mc.player.getBoundingBox().expand(reach);
        List<LivingEntity> all = mc.world.getEntitiesByClass(LivingEntity.class, area, e -> true);
        List<LivingEntity> candidates = mc.world.getEntitiesByClass(LivingEntity.class, area, this::isValid);
        lastSeen = all.size() + "->" + candidates.size();
        Comparator<LivingEntity> comparator = switch (sort.index()) {
            case 1 -> Comparator.comparingDouble(this::reachTo);
            case 2 -> Comparator.comparingDouble(LivingEntity::getHealth);
            default -> Comparator.comparingDouble(this::angleTo);
        };

        LivingEntity best = null;
        int inReach = 0;
        double bestAngle = 999.0;
        for (LivingEntity candidate : candidates) {
            if (serverReach(candidate) > reach) {
                continue;
            }
            inReach++;
            double candidateAngle = angleTo(candidate);
            if (candidateAngle < bestAngle) {
                bestAngle = candidateAngle;
            }
            // The current target is held by the spoofed look, a new one must be
            // reachable by the camera; otherwise a silent aura drops its target.
            double effective = viewAngle(candidate);
            if (effective > view) {
                continue;
            }
            if (!ignoreWalls.get() && !hasLineOfSight(candidate)) {
                continue;
            }
            if (best == null || comparator.compare(candidate, best) < 0) {
                best = candidate;
            }
        }
        lastScan = inReach + "/" + String.format(Locale.ROOT, "%.0f", bestAngle);
        return best;
    }

    /** Camera angle to the target; FOV is a camera rule and stays one. */
    private double viewAngle(LivingEntity entity) {
        return angleTo(entity);
    }

    private double angleTo(LivingEntity entity) {
        float[] angles = RotationUtil.angles(mc.player.getEyePos(), entity.getBoundingBox().getCenter());
        return Math.hypot(MathHelper.wrapDegrees(angles[0] - mc.player.getYaw()),
                angles[1] - mc.player.getPitch());
    }

    private boolean isValid(LivingEntity entity) {
        if (entity.getEntityWorld() != mc.world || entity == mc.player || entity instanceof ArmorStandEntity
                || !entity.isAlive() || entity.isRemoved() || entity.isSpectator()) {
            return false;
        }
        if (ignoreInvisible.get() && entity.isInvisible()) {
            return false;
        }
        if (ignoreNamed.get() && entity.hasCustomName()) {
            return false;
        }
        if (ignoreTeam.get() && entity.isTeammate(mc.player)) {
            return false;
        }

        if (entity instanceof PlayerEntity player) {
            if (!players.get() || player.isSpectator()
                    || Friends.contains(player.getName().getString())) {
                return false;
            }
            // Absent from the player list means vanished staff: the server rejects
            // those hits and logs them, which is exactly how the ban happens.
            if (ignoreVanished.get() && vanished(player)) {
                return false;
            }
            if (ignoreCreative.get() && player.isCreative()) {
                return false;
            }
            if (ignoreNaked.get() && isNaked(player)) {
                return false;
            }
            return !antibot.get() || !isBot(player);
        }
        if (entity instanceof MannequinEntity) {
            // Player-shaped lab bots are Mannequins; treat them as players.
            return players.get();
        }
        if (entity instanceof MerchantEntity) {
            return villagers.get();
        }
        if (entity instanceof AnimalEntity) {
            return animals.get();
        }
        if (entity instanceof Monster) {
            if (!hostiles.get()) {
                return false;
            }
            if (onlyAngryHostiles.get() && entity instanceof Angerable angry
                    && !angry.hasAngerTime() && !targetsPlayer(entity)) {
                return false;
            }
            return true;
        }
        if (entity instanceof MobEntity) {
            return mobs.get();
        }
        return false;
    }

    private boolean targetsPlayer(LivingEntity entity) {
        return entity instanceof MobEntity mob && mob.getTarget() == mc.player;
    }

    private boolean isNaked(PlayerEntity player) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (!player.getEquippedStack(slot).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Vanish hides staff from the tab list while their entity stays in the world.
     * A hit on such an entity is refused server side and logged as cheat use.
     */
    private boolean vanished(PlayerEntity player) {
        return mc.getNetworkHandler() != null
                && mc.getNetworkHandler().getPlayerListEntry(player.getUuid()) == null;
    }

    /**
     * Catlean's Antibot default. NPCs spawned by plugins are usually UUID v2 or
     * missing from the tab list; a couple of name patterns cover the rest.
     */
    private boolean isBot(PlayerEntity player) {
        if (player.getUuid().version() == 2) {
            return true;
        }
        String name = player.getName().getString().toLowerCase(Locale.ROOT);
        if (name.startsWith("bot_") || name.startsWith("bot-")
                || name.startsWith("[npc]") || name.contains("npc")) {
            return true;
        }
        return mc.getNetworkHandler() != null
                && mc.getNetworkHandler().getPlayerListEntry(player.getUuid()) == null;
    }
}
