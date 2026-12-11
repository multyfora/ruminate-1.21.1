package net.multyfora.ruminate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

final class Tracker {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SCAN_INTERVAL = 10;
    private static final int REFRESH_INTERVAL = 3;
    private static final float FADE_STEP = 1.0F / 7.0F;
    private static final float DONE_STEP = 1.0F / 16.0F;
    private static final float SIGHT_STEP = 1.0F / 5.0F;
    private static final float FLASH_THRESHOLD = 0.25F;

    static final Map<String, Slot> SLOTS = new LinkedHashMap<>();
    private static final Collector COLLECTOR = new Collector();
    private static int ticks;
    static int renderTicks;
    private static boolean wasActive;
    static double refreshMillis;
    static int collected;

    private Tracker() {
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            reset();
            return;
        }
        if (!mc.isPaused()) {
            renderTicks = (renderTicks + 1) % 1_728_000;
        }
        List<Source> visible = new ArrayList<>();
        boolean rescan = false;
        for (Source source : Ruminate.SOURCES) {
            boolean shown = visible(source, player);
            if (shown) {
                visible.add(source);
                rescan |= !source.wasVisible && source.type != null;
            } else {
                source.found.clear();
            }
            source.wasVisible = shown;
        }
        if (visible.isEmpty() && SLOTS.isEmpty()) {
            wasActive = false;
            return;
        }
        ticks++;
        boolean active = !visible.isEmpty();
        Vec3 eye = player.getEyePosition();
        if (active && (rescan || !wasActive || ticks % SCAN_INTERVAL == 0)) {
            scan(level, eye, visible);
        }
        if (!active || !wasActive || ticks % REFRESH_INTERVAL == 0) {
            refresh(level, player, eye, visible);
        }
        wasActive = active;
        advance(eye);
    }

    private static void reset() {
        SLOTS.clear();
        for (Source source : Ruminate.SOURCES) {
            source.found.clear();
            source.wasVisible = false;
        }
        wasActive = false;
    }

    private static boolean visible(Source source, LocalPlayer player) {
        if (RuminateConfig.mode() == RuminateConfig.Mode.OFF) {
            return false;
        }
        try {
            return source.visibleTo(player);
        } catch (RuntimeException e) {
            fail(source, e);
            return false;
        }
    }

    private static void fail(Source source, RuntimeException e) {
        if (!source.failed) {
            source.failed = true;
            LOGGER.error("Ruminate hint source {} threw; its hints are skipped until it recovers", source.id(), e);
        }
    }

    private static void scan(ClientLevel level, Vec3 eye, List<Source> visible) {
        List<Source> watchers = new ArrayList<>();
        double radius = 0.0D;
        for (Source source : visible) {
            if (source.type != null) {
                source.found.clear();
                watchers.add(source);
                radius = Math.max(radius, source.range() + source.reach());
            }
        }
        if (watchers.isEmpty()) {
            return;
        }
        int chunkX = SectionPos.blockToSectionCoord(eye.x);
        int chunkZ = SectionPos.blockToSectionCoord(eye.z);
        int chunks = Mth.ceil(radius / 16.0D);
        for (int dx = -chunks; dx <= chunks; dx++) {
            for (int dz = -chunks; dz <= chunks; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX + dx, chunkZ + dz);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    double distance = Vec3.atCenterOf(be.getBlockPos()).distanceTo(eye);
                    for (Source source : watchers) {
                        if (source.type.isInstance(be) && distance <= source.range() + source.reach()) {
                            source.found.add(be);
                        }
                    }
                }
            }
        }
    }

    private static void refresh(ClientLevel level, LocalPlayer player, Vec3 eye, List<Source> visible) {
        long started = System.nanoTime();
        Collector collector = COLLECTOR;
        collector.begin(level, player, eye);
        for (Source source : visible) {
            collector.source = source;
            boolean ok = true;
            if (source.type == null) {
                ok = collect(source, () -> source.global.collect(collector));
            } else {
                source.found.removeIf(be -> be.isRemoved() || be.getLevel() != level);
                for (BlockEntity be : source.found) {
                    ok &= collect(source, () -> source.blockEntities.collect(be, collector));
                }
            }
            if (ok) {
                source.failed = false;
            }
        }
        Set<String> seen = new HashSet<>();
        collected = collector.entries.size();
        for (Collector.Entry entry : collector.entries) {
            Hint hint = entry.hint().resolve(level);
            if (hint.distanceTo(eye) > entry.source().range()) {
                continue;
            }
            Slot slot = SLOTS.get(entry.key());
            if (!hint.done()) {
                seen.add(entry.key());
                if (slot == null) {
                    slot = new Slot(hint, entry.source());
                    SLOTS.put(entry.key(), slot);
                }
                slot.hint = hint;
                slot.puppet = puppet(slot.puppet, hint, level);
                slot.source = entry.source();
                slot.wanted = true;
                slot.done = slot.prevDone = -1.0F;
                slot.inSight = hint.labelled() && inSight(level, eye, hint.labelAnchor(), entry.source().labelRange());
            } else if (slot != null && !slot.finishing() && slot.fade > FLASH_THRESHOLD) {
                seen.add(entry.key());
                slot.hint = hint;
                slot.puppet = puppet(slot.puppet, hint, level);
                slot.finish();
            }
        }
        collector.end();
        Set<Source> shown = new HashSet<>(visible);
        for (Map.Entry<String, Slot> entry : SLOTS.entrySet()) {
            if (seen.contains(entry.getKey())) {
                continue;
            }
            Slot slot = entry.getValue();
            Hint hint = slot.hint;
            if (shown.contains(slot.source) && slot.wanted && !slot.finishing() && slot.fade > FLASH_THRESHOLD
                    && (hint.ghost() != null || hint.fluid() != null) && hint.satisfiedBy(level)) {
                slot.finish();
            }
            slot.wanted = false;
        }
        double millis = (System.nanoTime() - started) / 1.0E6D;
        refreshMillis = refreshMillis == 0.0D ? millis : refreshMillis * 0.9D + millis * 0.1D;
    }

    private static boolean collect(Source source, Runnable work) {
        try {
            work.run();
            return true;
        } catch (RuntimeException e) {
            fail(source, e);
            return false;
        }
    }

    private static boolean inSight(ClientLevel level, Vec3 eye, Vec3 anchor, double labelRange) {
        if (anchor.distanceTo(eye) > labelRange) {
            return false;
        }
        if (RuminateConfig.throughWalls()) {
            return true;
        }
        return level.clip(new ClipContext(eye, anchor, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private static Puppet puppet(Puppet current, Hint hint, ClientLevel level) {
        EntityGhost ghost = hint.entity();
        return ghost == null ? null : Puppet.sync(current, ghost, hint.entityAt(), level);
    }

    private static void advance(Vec3 eye) {
        Iterator<Slot> iterator = SLOTS.values().iterator();
        while (iterator.hasNext()) {
            Slot slot = iterator.next();
            if (slot.puppet != null && slot.hint.entity() != null) {
                slot.puppet.tick(slot.hint.entity(), slot.hint.entityAt(), eye);
            }
            slot.prevFade = slot.fade;
            slot.prevDone = slot.done;
            slot.prevSight = slot.sight;
            slot.sight = slot.inSight ? Math.min(1.0F, slot.sight + SIGHT_STEP)
                    : Math.max(0.0F, slot.sight - SIGHT_STEP);
            if (slot.finishing()) {
                slot.done += DONE_STEP;
                if (slot.done >= 1.0F) {
                    iterator.remove();
                }
                continue;
            }
            float target = slot.wanted ? 1.0F : 0.0F;
            slot.fade = slot.fade < target ? Math.min(target, slot.fade + FADE_STEP)
                    : Math.max(target, slot.fade - FADE_STEP);
            if (!slot.wanted && slot.fade <= 0.0F && slot.prevFade <= 0.0F) {
                iterator.remove();
            }
        }
    }
}
