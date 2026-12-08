package meteorshower;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Owns the shower state and every in-flight meteor.
 * Meteors are pure simulation (no entities): a position, a velocity, and particles.
 */
public final class MeteorShowerManager {
    private static final int MAX_AGE_TICKS = 1200;
    private static final double PARTICLE_RANGE = 256.0;

    private final MeteorConfig config;
    private final RandomSource random = RandomSource.create();
    private final List<Meteor> meteors = new ArrayList<>();

    private int ticksRemaining = 0;
    private double intensity = 1.0;

    public MeteorShowerManager(MeteorConfig config) {
        this.config = config;
    }

    // ---------------------------------------------------------------- state

    public boolean isActive() {
        return ticksRemaining > 0;
    }

    public int secondsRemaining() {
        return ticksRemaining / 20;
    }

    public int activeMeteors() {
        return meteors.size();
    }

    public int randomDurationTicks() {
        int seconds = config.minDurationSeconds
                + random.nextInt(config.maxDurationSeconds - config.minDurationSeconds + 1);
        return seconds * 20;
    }

    public void start(MinecraftServer server, int durationTicks, double intensity) {
        boolean wasActive = isActive();
        this.ticksRemaining = Math.max(1, durationTicks);
        this.intensity = intensity;
        if (!wasActive) {
            broadcast(server, "A meteor shower has begun. Look to the sky!");
        }
    }

    public boolean stop(MinecraftServer server) {
        if (!isActive()) {
            return false;
        }
        ticksRemaining = 0;
        broadcast(server, "The meteor shower has ended.");
        return true;
    }

    public void reset() {
        ticksRemaining = 0;
        meteors.clear();
    }

    // ----------------------------------------------------------------- tick

    public void tick(MinecraftServer server) {
        if (isActive()) {
            ticksRemaining--;
            spawnMeteors(server);
            if (ticksRemaining == 0) {
                broadcast(server, "The meteor shower has ended.");
            }
        } else if (config.randomShowers && !server.getPlayerList().getPlayers().isEmpty()) {
            double perTick = 1.0 / (config.averageMinutesBetweenShowers * 60.0 * 20.0);
            if (random.nextDouble() < perTick) {
                start(server, randomDurationTicks(), 0.75 + random.nextDouble() * 0.75);
            }
        }

        Iterator<Meteor> it = meteors.iterator();
        while (it.hasNext()) {
            if (tickMeteor(it.next())) {
                it.remove();
            }
        }
    }

    // -------------------------------------------------------------- spawning

    private void spawnMeteors(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        double chance = config.meteorsPerSecondPerPlayer * intensity / 20.0;
        for (ServerPlayer player : overworld.players()) {
            if (meteors.size() >= config.maxActiveMeteors) {
                return;
            }
            if (random.nextDouble() < chance) {
                spawnMeteorNear(overworld, player);
            }
        }
    }

    private void spawnMeteorNear(ServerLevel level, ServerPlayer player) {
        // Where it should land: a random spot in a ring around the player.
        double angle = random.nextDouble() * Math.PI * 2.0;
        double dist = Mth.lerp(random.nextDouble(), config.minSpawnDistance, config.maxSpawnDistance);
        double targetX = player.getX() + Math.cos(angle) * dist;
        double targetZ = player.getZ() + Math.sin(angle) * dist;

        // Fall direction: mostly down, with a random sideways drift.
        double driftAngle = random.nextDouble() * Math.PI * 2.0;
        double drift = 0.25 + random.nextDouble() * 0.6;
        Vec3 dir = new Vec3(Math.cos(driftAngle) * drift, -1.0, Math.sin(driftAngle) * drift).normalize();
        Vec3 velocity = dir.scale(config.meteorSpeed * (0.8 + random.nextDouble() * 0.5));

        // Back-project from the landing spot so it comes down from high in the sky.
        double startY = Math.min(player.getY() + 140.0, level.getMaxY() - 2);
        double fallHeight = Math.max(20.0, startY - player.getY());
        double t = fallHeight / -dir.y;
        double startX = targetX - dir.x * t;
        double startZ = targetZ - dir.z * t;

        meteors.add(new Meteor(level, startX, startY, startZ, velocity));
    }

    // ------------------------------------------------------------ simulation

    /** @return true when the meteor is finished and should be removed. */
    private boolean tickMeteor(Meteor m) {
        if (++m.age > MAX_AGE_TICKS) {
            return true;
        }
        ServerLevel level = m.level;

        // Sub-step so a fast meteor can't skip through a wall.
        int steps = Math.max(1, (int) Math.ceil(m.velocity.length()));
        double sx = m.velocity.x / steps;
        double sy = m.velocity.y / steps;
        double sz = m.velocity.z / steps;

        for (int i = 0; i < steps; i++) {
            m.x += sx;
            m.y += sy;
            m.z += sz;

            if (m.y < level.getMinY()) {
                return true; // fell into the void / unloaded area, fizzles out
            }
            BlockPos pos = BlockPos.containing(m.x, m.y, m.z);
            if (level.hasChunkAt(pos) && !level.getBlockState(pos).isAir()) {
                impact(level, m.x, m.y, m.z, pos);
                return true;
            }
            trail(level, m.x, m.y, m.z);
        }
        return false;
    }

    private void trail(ServerLevel level, double x, double y, double z) {
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(x, y, z) > PARTICLE_RANGE * PARTICLE_RANGE) {
                continue;
            }
            // overrideLimiter + alwaysShow so high-altitude meteors are visible from far away
            level.sendParticles(player, ParticleTypes.FLAME, true, true,
                    x, y, z, 4, 0.2, 0.2, 0.2, 0.02);
            level.sendParticles(player, ParticleTypes.LARGE_SMOKE, true, true,
                    x, y, z, 2, 0.35, 0.35, 0.35, 0.0);
        }
    }

    private void impact(ServerLevel level, double x, double y, double z, BlockPos pos) {
        Level.ExplosionInteraction interaction = config.breakBlocks
                ? Level.ExplosionInteraction.TNT
                : Level.ExplosionInteraction.NONE;
        level.explode(null, x, y, z, config.explosionPower, config.setFires, interaction);

        // Leave a "meteorite" in the crater sometimes.
        if (random.nextDouble() < config.meteoriteChance && level.getBlockState(pos).isAir()) {
            level.setBlockAndUpdate(pos, Blocks.MAGMA_BLOCK.defaultBlockState());
        }
    }

    // ------------------------------------------------------------------ misc

    private void broadcast(MinecraftServer server, String message) {
        if (config.announceShowers) {
            server.getPlayerList().broadcastSystemMessage(
                    Component.literal(message).withStyle(ChatFormatting.GOLD), false);
        }
    }

    private static final class Meteor {
        final ServerLevel level;
        final Vec3 velocity;
        double x, y, z;
        int age;

        Meteor(ServerLevel level, double x, double y, double z, Vec3 velocity) {
            this.level = level;
            this.x = x;
            this.y = y;
            this.z = z;
            this.velocity = velocity;
        }
    }
}
