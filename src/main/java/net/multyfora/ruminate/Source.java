package net.multyfora.ruminate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class Source {

    public static final double DEFAULT_RANGE = 26.0D;
    public static final double DEFAULT_LABEL_RANGE = 12.0D;
    public static final int DEFAULT_REACH = 16;

    private final ResourceLocation id;
    @Nullable
    final Class<? extends BlockEntity> type;
    @Nullable
    final HintSource global;
    @Nullable
    final BlockEntityHintSource<BlockEntity> blockEntities;
    final List<BlockEntity> found = new ArrayList<>();
    boolean wasVisible;
    boolean failed;

    private volatile Predicate<? super Player> visibleWhen = player -> true;
    private volatile double range = DEFAULT_RANGE;
    private volatile double labelRange = DEFAULT_LABEL_RANGE;
    private volatile int reach = DEFAULT_REACH;

    Source(ResourceLocation id, @Nullable Class<? extends BlockEntity> type, @Nullable HintSource global,
            @Nullable BlockEntityHintSource<BlockEntity> blockEntities) {
        this.id = Objects.requireNonNull(id);
        this.type = type;
        this.global = global;
        this.blockEntities = blockEntities;
    }

    public ResourceLocation id() {
        return id;
    }

    public Source visibleWhen(Predicate<? super Player> condition) {
        visibleWhen = Objects.requireNonNull(condition);
        return this;
    }

    public Source range(double blocks) {
        range = Math.max(1.0D, blocks);
        return this;
    }

    public Source labelRange(double blocks) {
        labelRange = Math.max(0.0D, blocks);
        return this;
    }

    public Source reach(int blocks) {
        reach = Math.max(0, blocks);
        return this;
    }

    public double range() {
        return range;
    }

    public double labelRange() {
        return labelRange;
    }

    public int reach() {
        return reach;
    }

    public boolean visibleTo(Player player) {
        return visibleWhen.test(player);
    }

    public void remove() {
        Ruminate.SOURCES.remove(this);
    }
}
