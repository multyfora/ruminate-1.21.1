package net.multyfora.ruminate;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

final class Puppet {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final float HEAD_TURN = 75.0F;
    private static final Set<String> WARNED = Collections.synchronizedSet(new HashSet<>());
    private static final Map<Class<?>, Map<String, Field>> STATES = new HashMap<>();
    private static Field particleQueue;
    private static boolean particlesBlind;
    private static boolean ticking;

    private final Object identity;
    @Nullable
    private final Entity entity;
    private final Map<String, Integer> started = new HashMap<>();
    private boolean broken;

    private Puppet(EntityGhost ghost, Vec3 at, ClientLevel level) {
        identity = ghost.identity();
        Entity made = null;
        try {
            made = ghost.create(level);
            if (made != null) {
                made.setSilent(true);
                made.setNoGravity(true);
                made.setInvulnerable(true);
                made.noPhysics = true;
                made.setOnGround(true);
                ghost.prepare(made);
                made.moveTo(at.x, at.y, at.z, ghost.yaw(), 0.0F);
                if (made instanceof LivingEntity living) {
                    living.yBodyRot = living.yBodyRotO = ghost.yaw();
                    living.yHeadRot = living.yHeadRotO = ghost.yaw();
                }
                ghost.refresh(made);
            } else {
                warn("create:" + EntityType.getKey(ghost.type()), "Ruminate could not create a ghost of {}",
                        EntityType.getKey(ghost.type()), null);
            }
        } catch (RuntimeException e) {
            warn("create:" + EntityType.getKey(ghost.type()), "Ruminate could not create a ghost of {}",
                    EntityType.getKey(ghost.type()), e);
            made = null;
        }
        entity = made;
    }

    static Puppet sync(@Nullable Puppet current, EntityGhost ghost, Vec3 at, ClientLevel level) {
        if (current != null && current.identity.equals(ghost.identity())
                && (current.entity == null || current.entity.level() == level)) {
            return current;
        }
        return new Puppet(ghost, at, level);
    }

    @Nullable
    Entity entity() {
        return entity;
    }

    static boolean ticking() {
        return ticking;
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private static Deque<Particle> particleQueue() {
        if (particlesBlind) {
            return null;
        }
        try {
            if (particleQueue == null) {
                Field found = ParticleEngine.class.getDeclaredField("particlesToAdd");
                found.setAccessible(true);
                particleQueue = found;
            }
            return particleQueue.get(Minecraft.getInstance().particleEngine) instanceof Deque<?> deque
                    ? (Deque<Particle>) deque
                    : null;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            particlesBlind = true;
            LOGGER.warn("Ruminate cannot hide particles from entity ghosts", ex);
            return null;
        }
    }

    void tick(EntityGhost ghost, Vec3 at, Vec3 eye) {
        if (entity == null) {
            return;
        }
        Entity e = entity;
        LivingEntity living = e instanceof LivingEntity l ? l : null;
        float walked = living != null ? living.walkAnimation.position() : 0.0F;
        int swung = living != null ? living.swingTime : 0;
        e.setOldPosAndRot();
        if (living != null) {
            living.yBodyRotO = living.yBodyRot;
            living.yHeadRotO = living.yHeadRot;
        }
        int age = e.tickCount;
        if (ghost.ticks() && !broken) {
            e.noPhysics = true;
            Deque<Particle> queue = ghost.keepsParticles() ? null : particleQueue();
            int queued = queue != null ? queue.size() : 0;
            ticking = true;
            try {
                e.tick();
            } catch (RuntimeException ex) {
                broken = true;
                warn("tick:" + EntityType.getKey(e.getType()), "Ruminate stopped ticking the ghost of {}",
                        EntityType.getKey(e.getType()), ex);
            } finally {
                ticking = false;
            }
            while (queue != null && queue.size() > queued && queue.peekLast().getParticleGroup().isEmpty()) {
                queue.pollLast();
            }
        }
        if (e.tickCount == age) {
            e.tickCount++;
        }
        e.setPos(at.x, at.y, at.z);
        e.setDeltaMovement(Vec3.ZERO);
        turn(e, living, ghost, at, eye);
        try {
            ghost.refresh(e);
        } catch (RuntimeException ex) {
            warn("update:" + EntityType.getKey(e.getType()), "Ruminate ghost update of {} threw",
                    EntityType.getKey(e.getType()), ex);
        }
        if (living != null) {
            animateLimbs(living, ghost, walked, swung);
        }
        playAnimations(e, ghost);
    }

    private static void turn(Entity e, @Nullable LivingEntity living, EntityGhost ghost, Vec3 at, Vec3 eye) {
        float body = ghost.facesPlayer() ? yawTowards(at, eye) : ghost.yaw();
        float head = body;
        float pitch = 0.0F;
        if (ghost.looksAtPlayer()) {
            Vec3 from = at.add(0.0D, e.getEyeHeight() * ghost.scale(), 0.0D);
            head = body + Mth.clamp(Mth.wrapDegrees(yawTowards(from, eye) - body), -HEAD_TURN, HEAD_TURN);
            Vec3 toward = eye.subtract(from);
            pitch = (float) -(Mth.atan2(toward.y, toward.horizontalDistance()) * Mth.RAD_TO_DEG);
        }
        e.setYRot(body);
        e.setXRot(Mth.clamp(pitch, -60.0F, 60.0F));
        if (living != null) {
            living.yBodyRot = body;
            living.yHeadRot = head;
        }
    }

    private static float yawTowards(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90.0F;
    }

    private static void animateLimbs(LivingEntity living, EntityGhost ghost, float walked, int swung) {
        float speed = ghost.walkingSpeed();
        if (speed > 0.0F) {
            if (living.walkAnimation.position() == walked) {
                living.walkAnimation.update(speed, 1.0F);
            } else {
                living.walkAnimation.setSpeed(speed);
            }
        }
        int every = ghost.swingEvery();
        if (every > 0) {
            boolean ticked = living.swingTime != swung;
            if (living.tickCount % every == 0) {
                living.swing(InteractionHand.MAIN_HAND);
            } else if (!ticked) {
                int duration = living.getCurrentSwingDuration();
                if (living.swinging) {
                    living.swingTime++;
                    if (living.swingTime >= duration) {
                        living.swingTime = 0;
                        living.swinging = false;
                    }
                } else {
                    living.swingTime = 0;
                }
                living.attackAnim = (float) living.swingTime / duration;
            }
        }
    }

    private void playAnimations(Entity e, EntityGhost ghost) {
        for (Map.Entry<String, Integer> wanted : ghost.animations().entrySet()) {
            AnimationState state = state(e, wanted.getKey());
            if (state == null) {
                continue;
            }
            int every = wanted.getValue();
            Integer last = started.get(wanted.getKey());
            if (last == null || every > 0 && e.tickCount - last >= every) {
                state.start(e.tickCount);
                started.put(wanted.getKey(), e.tickCount);
            } else if (!state.isStarted()) {
                state.start(last);
            }
        }
    }

    @Nullable
    private static AnimationState state(Entity e, String name) {
        Field field = states(e.getClass()).get(simplify(name));
        if (field == null) {
            warn("animation:" + e.getClass().getName() + ":" + name,
                    "Ruminate found no animation {} on {}; it has {}", name, EntityType.getKey(e.getType()),
                    animationNames(e));
            return null;
        }
        try {
            return (AnimationState) field.get(e);
        } catch (IllegalAccessException ex) {
            return null;
        }
    }

    static List<String> animationNames(Entity e) {
        return new ArrayList<>(states(e.getClass()).keySet());
    }

    List<String> animationNames() {
        return entity == null ? List.of() : animationNames(entity);
    }

    private static Map<String, Field> states(Class<?> type) {
        return STATES.computeIfAbsent(type, key -> {
            Map<String, Field> found = new LinkedHashMap<>();
            for (Class<?> at = key; at != null && at != Object.class; at = at.getSuperclass()) {
                for (Field field : at.getDeclaredFields()) {
                    if (field.getType() != AnimationState.class || Modifier.isStatic(field.getModifiers())) {
                        continue;
                    }
                    try {
                        field.setAccessible(true);
                    } catch (RuntimeException ex) {
                        continue;
                    }
                    found.putIfAbsent(simplify(field.getName()), field);
                }
            }
            return found;
        });
    }

    private static String simplify(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String suffix : new String[] { "animationstate", "animation", "state" }) {
            if (lower.endsWith(suffix) && lower.length() > suffix.length()) {
                return lower.substring(0, lower.length() - suffix.length());
            }
        }
        return lower;
    }

    private static void warn(String key, String message, Object subject, @Nullable Object extra) {
        if (!WARNED.add(key)) {
            return;
        }
        if (extra instanceof Throwable error) {
            LOGGER.warn(message, subject, error);
        } else if (extra != null) {
            LOGGER.warn(message, subject, extra);
        } else {
            LOGGER.warn(message, subject);
        }
    }

    private static void warn(String key, String message, Object first, Object second, Object third) {
        if (WARNED.add(key)) {
            LOGGER.warn(message, first, second, third);
        }
    }
}
