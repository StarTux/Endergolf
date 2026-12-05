package com.cavetale.endergolf;

import com.cavetale.core.struct.Cuboid;
import com.cavetale.core.struct.Vec3i;
import com.cavetale.mytems.util.Collision;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.SulfurCube;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

final class BallPreview {
    private BallPreview() { }

    static Block findSupport(final World world, final BoundingBox box) {
        final BoundingBox feet = new BoundingBox(box.getMinX() + 0.001, box.getMinY() - 0.04, box.getMinZ() + 0.001,
                                                 box.getMaxX() - 0.001, box.getMinY(), box.getMaxZ() - 0.001);
        Block support = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Block block : Collision.getCollidingBlocks(world, feet)) {
            final double distance = Math.hypot(block.getX() + 0.5 - box.getCenterX(), block.getZ() + 0.5 - box.getCenterZ());
            if (distance < nearest) {
                nearest = distance;
                support = block;
            }
        }
        return support;
    }

    static boolean crosses(final Cuboid area, final Vector start, final Vector movement) {
        final BoundingBox box = area.toBoundingBox();
        return box.contains(start)
            || movement.lengthSquared() > 0.0 && box.rayTrace(start, movement, movement.length()) != null;
    }

    static boolean resize(final World world, final BoundingBox box, final double scale, final double desiredScale) {
        if (scale == desiredScale) return false;
        final double ratio = desiredScale / scale;
        final double halfWidth = box.getWidthX() * ratio * 0.5;
        final double halfDepth = box.getWidthZ() * ratio * 0.5;
        final double x = box.getCenterX();
        final double y = box.getMinY();
        final double z = box.getCenterZ();
        final BoundingBox resized = new BoundingBox(x - halfWidth, y, z - halfDepth,
                                                    x + halfWidth, y + box.getHeight() * ratio, z + halfDepth);
        if (desiredScale > scale && (!chunksLoaded(world, resized) || Collision.collidesWithBlock(world, resized))) return false;
        box.copy(resized);
        return true;
    }

    static void draw(final Game game, final GamePlayer gp, final Player player, final Vector velocity) {
        final World world = game.getWorld();
        final SulfurCube ball = gp.getBall();
        final BoundingBox box = ball.getBoundingBox();
        final double gravity = ball.getAttribute(Attribute.GRAVITY).getValue();
        final double airDrag = friction(0.91, ball.getAttribute(Attribute.AIR_DRAG_MODIFIER).getValue());
        final double frictionModifier = ball.getAttribute(Attribute.FRICTION_MODIFIER).getValue();
        final double bounciness = ball.getAttribute(Attribute.BOUNCINESS).getValue();
        double scale = ball.getAttribute(Attribute.SCALE).getBaseValue();
        for (int tick = 0; tick < 60; tick += 1) {
            final BoundingBox sweep = box.clone().expandDirectional(velocity).expand(0.05);
            if (!chunksLoaded(world, sweep) || box.getMinY() < world.getMinHeight()) break;
            final Vector start = box.getCenter();
            final Block support = findSupport(world, box);
            final double dy = move(world, box, 0.0, velocity.getY(), 0.0);
            final double dx;
            final double dz;
            if (Math.abs(velocity.getX()) >= Math.abs(velocity.getZ())) {
                dx = move(world, box, velocity.getX(), 0.0, 0.0);
                dz = move(world, box, 0.0, 0.0, velocity.getZ());
            } else {
                dz = move(world, box, 0.0, 0.0, velocity.getZ());
                dx = move(world, box, velocity.getX(), 0.0, 0.0);
            }
            final Vector movement = new Vector(dx, dy, dz);
            final Vector end = box.getCenter();
            final boolean hole = crosses(game.getHoleArea(), start.clone().setY(box.getMinY() - dy), movement);
            final Location location = end.toLocation(world);
            final Block block = location.getBlock();
            final boolean hazard = block.isLiquid() || game.isInDeadZone(Vec3i.of(block));
            final boolean collision = dx != velocity.getX() || dz != velocity.getZ() || dy != velocity.getY() && velocity.getY() > 0;
            if (movement.lengthSquared() > 0.01 || hole || hazard || collision) {
                if (movement.lengthSquared() > 1.0) {
                    gp.pushPreviewEntity(start.add(movement.clone().multiply(0.5)).toLocation(world), player, false);
                }
                gp.pushPreviewEntity(end.toLocation(world), player, hole || hazard || collision);
            }
            if (hole || hazard) break;
            location.setY(box.getMinY());
            final double desiredScale = game.getBallScale(location);
            if (resize(world, box, scale, desiredScale)) scale = desiredScale;
            final Block landing = findSupport(world, box);
            final boolean grounded = landing != null && velocity.getY() <= 0.0;
            if (grounded && movement.lengthSquared() < 0.0004 && velocity.lengthSquared() < 0.01) break;
            final double groundDrag = support == null || velocity.getY() > 0.0
                ? 1.0 : friction(support.getType().getSlipperiness(), frictionModifier);
            final double bounce = bounce(landing, bounciness);
            velocity.setX((dx == velocity.getX() ? dx : -velocity.getX() * bounciness) * airDrag * groundDrag);
            velocity.setZ((dz == velocity.getZ() ? dz : -velocity.getZ() * bounciness) * airDrag * groundDrag);
            final double vertical = dy == velocity.getY() ? dy : -velocity.getY() * bounce;
            velocity.setY((vertical - gravity) * airDrag);
            if (landing == null) game.applyWeather(velocity, gp);
        }
    }

    private static double friction(final double base, final double modifier) {
        return Math.clamp(1.0 - (1.0 - base) * modifier, 0.0, 1.0);
    }

    private static double bounce(final Block landing, final double bounciness) {
        if (landing == null) return bounciness;
        if (landing.getType() == Material.SLIME_BLOCK) return 1.0;
        if (Tag.BEDS.isTagged(landing.getType())) return Math.max(bounciness, 0.66);
        return bounciness;
    }

    private static boolean chunksLoaded(final World world, final BoundingBox box) {
        for (int x = box.getMin().getBlockX() >> 4; x <= box.getMax().getBlockX() >> 4; x += 1) {
            for (int z = box.getMin().getBlockZ() >> 4; z <= box.getMax().getBlockZ() >> 4; z += 1) {
                if (!world.isChunkLoaded(x, z)) return false;
            }
        }
        return true;
    }

    private static double move(final World world, final BoundingBox box, final double dx, final double dy, final double dz) {
        if (dx == 0.0 && dy == 0.0 && dz == 0.0) return 0.0;
        final boolean xAxis = dx != 0.0;
        final boolean yAxis = dy != 0.0;
        final BoundingBox sweep = box.clone().expandDirectional(dx, dy, dz);
        final double min = xAxis ? box.getMinX() : yAxis ? box.getMinY() : box.getMinZ();
        final double max = xAxis ? box.getMaxX() : yAxis ? box.getMaxY() : box.getMaxZ();
        double distance = dx + dy + dz;
        for (Block block : Collision.getCollidingBlocks(world, sweep)) {
            for (BoundingBox shape : block.getCollisionShape().getBoundingBoxes()) {
                final BoundingBox obstacle = shape.shift(block.getX(), block.getY(), block.getZ());
                if (!sweep.overlaps(obstacle)) continue;
                final double obstacleMin = xAxis ? obstacle.getMinX() : yAxis ? obstacle.getMinY() : obstacle.getMinZ();
                final double obstacleMax = xAxis ? obstacle.getMaxX() : yAxis ? obstacle.getMaxY() : obstacle.getMaxZ();
                if (distance > 0.0 && obstacleMin >= max) {
                    distance = Math.min(distance, obstacleMin - max);
                } else if (distance < 0.0 && obstacleMax <= min) {
                    distance = Math.max(distance, obstacleMax - min);
                }
            }
        }
        box.shift(xAxis ? distance : 0.0, yAxis ? distance : 0.0, !xAxis && !yAxis ? distance : 0.0);
        return distance;
    }
}
