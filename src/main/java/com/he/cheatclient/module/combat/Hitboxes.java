package com.he.cheatclient.module.combat;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.NumberSetting;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

public class Hitboxes extends Module {
    public static Hitboxes INSTANCE;

    private final NumberSetting expand = add(new NumberSetting("Expand", 0.3, 0.0, 1.5, 0.05));
    private final NumberSetting range = add(new NumberSetting("Range", 32, 4, 128, 4));
    private final BoolSetting players = add(new BoolSetting("Players", true));
    private final BoolSetting mobs = add(new BoolSetting("Mobs", false));
    private final BoolSetting render = add(new BoolSetting("Render", true));

    public Hitboxes() {
        super("Hitboxes", "Enlarges entity hitboxes for easier hits", Category.COMBAT);
        INSTANCE = this;
    }

    /** Extra margin for the client-side target raycast; the server still uses the real box. */
    public float marginFor(Entity entity) {
        if (!isEnabled() || !isTarget(entity)) {
            return 0.0f;
        }
        return expand.get().floatValue();
    }

    private boolean isTarget(Entity entity) {
        if (entity instanceof PlayerEntity player) {
            return players.get() && player != mc.player;
        }
        return mobs.get() && entity instanceof MobEntity;
    }

    @Override
    public void onRender(WorldRenderContext context) {
        if (!render.get() || mc.player == null || mc.world == null) {
            return;
        }
        float delta = mc.getRenderTickCounter().getTickProgress(false);
        Box area = mc.player.getBoundingBox().expand(range.get());

        try (GizmoDrawing.CollectorScope scope = context.worldRenderer().startDrawingGizmos()) {
            for (LivingEntity entity : mc.world.getEntitiesByClass(LivingEntity.class, area, this::isTarget)) {
                Vec3d lerped = entity.getLerpedPos(delta);
                Box box = entity.getBoundingBox().offset(lerped.subtract(entity.getEntityPos()))
                        .expand(expand.get());
                GizmoDrawing.box(box, DrawStyle.stroked(0xFF3DFF6E, 1.0f));
            }
        }
    }
}
