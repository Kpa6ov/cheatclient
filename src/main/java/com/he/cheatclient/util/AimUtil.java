package com.he.cheatclient.util;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Optional;

public final class AimUtil {
    private AimUtil() {
    }

    /** Exact hitbox point along {@code look}, otherwise the nearest sampled surface point. */
    public static Vec3d aimPoint(LivingEntity entity, Vec3d eye, Vec3d look) {
        Box box = entity.getBoundingBox();
        double distance = Math.max(1.0, eye.distanceTo(box.getCenter()) + 1.0);

        Optional<Vec3d> hit = box.raycast(eye, eye.add(look.multiply(distance)));
        if (hit.isPresent()) {
            return hit.get();
        }

        Vec3d best = box.getCenter();
        double bestDistance = Double.MAX_VALUE;
        for (int x = 0; x <= 2; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = 0; z <= 2; z++) {
                    if (x == 1 && y == 1 && z == 1) {
                        continue;
                    }
                    Vec3d point = new Vec3d(axis(box.minX, box.maxX, x),
                            axis(box.minY, box.maxY, y), axis(box.minZ, box.maxZ, z));
                    double current = distanceToRay(point, eye, look);
                    if (current < bestDistance) {
                        bestDistance = current;
                        best = point;
                    }
                }
            }
        }
        return best;
    }

    private static double axis(double min, double max, int index) {
        return index == 0 ? min : index == 2 ? max : (min + max) / 2.0;
    }

    private static double distanceToRay(Vec3d point, Vec3d origin, Vec3d direction) {
        double along = Math.max(0.0, point.subtract(origin).dotProduct(direction));
        return point.distanceTo(origin.add(direction.multiply(along)));
    }
}
