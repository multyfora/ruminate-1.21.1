package net.multyfora.ruminate;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Blueprint {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ResourceLocation, Blueprint> LOADED = new ConcurrentHashMap<>();
    private static final Comparator<Entry> BOTTOM_UP = Comparator.<Entry>comparingInt(entry -> entry.pos().getY())
            .thenComparingInt(entry -> entry.pos().getZ())
            .thenComparingInt(entry -> entry.pos().getX());

    public static final Blueprint EMPTY = new Blueprint(List.of());

    record Entry(BlockPos pos, BlockState state, int step) {
    }

    public record Progress(int placed, int total, int step, int steps) {

        public boolean complete() {
            return placed >= total;
        }

        public float fraction() {
            return total == 0 ? 1.0F : placed / (float) total;
        }
    }

    private final List<Entry> entries;
    private final int steps;

    private Blueprint(List<Entry> entries) {
        Map<Integer, Integer> compact = new TreeMap<>();
        for (Entry entry : entries) {
            compact.put(entry.step(), 0);
        }
        int index = 0;
        for (Map.Entry<Integer, Integer> step : compact.entrySet()) {
            step.setValue(index++);
        }
        List<Entry> out = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            out.add(new Entry(entry.pos(), entry.state(), compact.get(entry.step())));
        }
        this.entries = List.copyOf(out);
        this.steps = Math.max(1, compact.size());
    }

    public static Builder builder() {
        return new Builder();
    }

    public static Blueprint of(Map<BlockPos, BlockState> blocks) {
        Builder builder = builder();
        blocks.forEach(builder::block);
        return builder.build();
    }

    public static Blueprint fromTemplate(StructureTemplate template) {
        return fromNbt(template.save(new CompoundTag()));
    }

    public static Blueprint fromNbt(CompoundTag tag) {
        int version = NbtUtils.getDataVersion(tag, 500);
        CompoundTag fixed = DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(), tag, version);
        HolderGetter<Block> lookup = BuiltInRegistries.BLOCK.asLookup();
        ListTag paletteTag = fixed.contains("palettes", Tag.TAG_LIST)
                ? fixed.getList("palettes", Tag.TAG_LIST).getList(0)
                : fixed.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> palette = new ArrayList<>(paletteTag.size());
        for (int i = 0; i < paletteTag.size(); i++) {
            palette.add(NbtUtils.readBlockState(lookup, paletteTag.getCompound(i)));
        }
        List<Entry> found = new ArrayList<>();
        ListTag blocks = fixed.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompound(i);
            int index = block.getInt("state");
            ListTag pos = block.getList("pos", Tag.TAG_INT);
            if (index < 0 || index >= palette.size() || pos.size() != 3) {
                continue;
            }
            BlockState state = palette.get(index);
            if (state.isAir() || state.is(Blocks.STRUCTURE_VOID)) {
                continue;
            }
            found.add(new Entry(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), state, 0));
        }
        found.sort(BOTTOM_UP);
        return new Blueprint(found);
    }

    public static Blueprint load(ResourceLocation id) {
        return LOADED.computeIfAbsent(id, Blueprint::read);
    }

    static void forgetLoaded() {
        LOADED.clear();
    }

    private static Blueprint read(ResourceLocation id) {
        ResourceLocation file = id.withPath(path -> "blueprints/" + path + ".nbt");
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            LOGGER.warn("Ruminate blueprint {} has no file at assets/{}/{}", id, file.getNamespace(), file.getPath());
            return EMPTY;
        }
        try (InputStream in = resource.get().open()) {
            return fromNbt(NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Ruminate could not read blueprint {}", id, e);
            return EMPTY;
        }
    }

    public Blueprint byLayer() {
        List<Entry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingInt(entry -> entry.pos().getY()));
        List<Entry> layered = new ArrayList<>(sorted.size());
        for (Entry entry : sorted) {
            layered.add(new Entry(entry.pos(), entry.state(), entry.pos().getY()));
        }
        return new Blueprint(layered);
    }

    public int size() {
        return entries.size();
    }

    public int steps() {
        return steps;
    }

    public Map<BlockPos, BlockState> blocks() {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (Entry entry : entries) {
            out.put(entry.pos(), entry.state());
        }
        return out;
    }

    public View show(BlockPos origin) {
        return new View(this, origin.immutable());
    }

    public static final class Builder {

        private final Map<BlockPos, Entry> entries = new LinkedHashMap<>();
        private int step;
        private boolean stepUsed;

        private Builder() {
        }

        public Builder block(BlockPos pos, BlockState state) {
            BlockPos at = pos.immutable();
            entries.remove(at);
            entries.put(at, new Entry(at, Objects.requireNonNull(state), step));
            stepUsed = true;
            return this;
        }

        public Builder block(int x, int y, int z, BlockState state) {
            return block(new BlockPos(x, y, z), state);
        }

        public Builder fill(BlockPos from, BlockPos to, BlockState state) {
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
                block(pos, state);
            }
            return this;
        }

        public Builder step() {
            if (stepUsed) {
                step++;
                stepUsed = false;
            }
            return this;
        }

        public Blueprint build() {
            return new Blueprint(new ArrayList<>(entries.values()));
        }
    }

    public static final class View {

        private final Blueprint blueprint;
        private final BlockPos origin;
        private Rotation rotation = Rotation.NONE;
        private Mirror mirror = Mirror.NONE;
        private int color = Hint.NEUTRAL;
        @Nullable
        private String id;
        @Nullable
        private Component title;
        private boolean labelled = true;
        @Nullable
        private Vec3 labelAt;
        private int limit;
        private boolean allSteps;
        private boolean outline;
        private Match match = Match.ORIENTATION;
        @Nullable
        private Consumer<Hint.Builder> style;

        private View(Blueprint blueprint, BlockPos origin) {
            this.blueprint = blueprint;
            this.origin = origin;
        }

        public View rotate(Rotation rotation) {
            this.rotation = Objects.requireNonNull(rotation);
            return this;
        }

        public View mirror(Mirror mirror) {
            this.mirror = Objects.requireNonNull(mirror);
            return this;
        }

        public View color(int rgb) {
            color = rgb & 0xFFFFFF;
            return this;
        }

        public View id(String id) {
            this.id = Objects.requireNonNull(id);
            return this;
        }

        public View label(Component title) {
            this.title = Objects.requireNonNull(title);
            labelled = true;
            return this;
        }

        public View labelAt(Vec3 point) {
            labelAt = Objects.requireNonNull(point);
            return this;
        }

        public View noLabel() {
            labelled = false;
            return this;
        }

        public View limit(int blocks) {
            limit = Math.max(0, blocks);
            return this;
        }

        public View allSteps() {
            allSteps = true;
            return this;
        }

        public View outline() {
            outline = true;
            return this;
        }

        public View matchBlock() {
            match = Match.BLOCK;
            return this;
        }

        public View matchOrientation() {
            match = Match.ORIENTATION;
            return this;
        }

        public View matchAll() {
            match = Match.ALL;
            return this;
        }

        public View matchProperties(Property<?>... properties) {
            match = Match.properties(properties);
            return this;
        }

        public View matches(Predicate<BlockState> test) {
            match = Match.custom(test);
            return this;
        }

        public View style(Consumer<Hint.Builder> style) {
            this.style = Objects.requireNonNull(style);
            return this;
        }

        public Progress progress(BlockGetter level) {
            return measure(level, null);
        }

        public Progress addTo(Hints hints) {
            return measure(hints.level(), hints);
        }

        private Progress measure(BlockGetter level, @Nullable Hints hints) {
            List<Entry> entries = blueprint.entries;
            int steps = blueprint.steps;
            int count = entries.size();
            BlockPos[] where = new BlockPos[count];
            BlockState[] what = new BlockState[count];
            boolean[] placed = new boolean[count];
            int[] totals = new int[steps];
            int[] done = new int[steps];
            int placedCount = 0;
            AABB bounds = null;
            for (int i = 0; i < count; i++) {
                Entry entry = entries.get(i);
                where[i] = StructureTemplate.transform(entry.pos(), mirror, rotation, BlockPos.ZERO).offset(origin);
                what[i] = entry.state().mirror(mirror).rotate(rotation);
                placed[i] = match.test(what[i], level.getBlockState(where[i]));
                totals[entry.step()]++;
                if (placed[i]) {
                    done[entry.step()]++;
                    placedCount++;
                }
                AABB cell = new AABB(where[i]);
                bounds = bounds == null ? cell : bounds.minmax(cell);
            }
            int current = 0;
            while (current < steps && done[current] >= totals[current]) {
                current++;
            }
            Progress progress = new Progress(placedCount, count, Math.min(current, steps - 1), steps);
            if (hints == null || bounds == null) {
                return progress;
            }
            int shown = 0;
            for (int i = 0; i < count && current < steps; i++) {
                if (placed[i] || (!allSteps && entries.get(i).step() != current)) {
                    continue;
                }
                if (limit > 0 && shown >= limit) {
                    break;
                }
                Hint.Builder hint = Hint.place(where[i], what[i]).color(color).match(match);
                if (id != null) {
                    hint.id(id);
                }
                if (style != null) {
                    style.accept(hint);
                }
                hints.add(hint);
                shown++;
            }
            if (labelled || outline) {
                hints.add(panel(bounds, progress));
            }
            return progress;
        }

        private Hint.Builder panel(AABB bounds, Progress progress) {
            Vec3 centre = bounds.getCenter();
            Hint.Builder panel = Hint.box(bounds)
                    .id((id != null ? id : "blueprint") + "/progress")
                    .color(color)
                    .labelAt(labelAt != null ? labelAt : new Vec3(centre.x, bounds.maxY + 0.35D, centre.z));
            if (!outline) {
                panel.noFrame();
            }
            if (labelled) {
                Component name = title != null ? title : Component.translatable("ruminate.blueprint.title");
                Component count = Component.translatable("ruminate.blueprint.placed", progress.placed(),
                        progress.total());
                if (progress.steps() > 1) {
                    panel.label(name, count, Component.translatable("ruminate.blueprint.step",
                            Math.min(progress.step() + 1, progress.steps()), progress.steps()));
                } else {
                    panel.label(name, count);
                }
            }
            return panel.done(progress.complete());
        }
    }
}
