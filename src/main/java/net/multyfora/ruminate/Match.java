package net.multyfora.ruminate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;

final class Match {

    private enum Mode {
        BLOCK, ORIENTATION, ALL, PROPERTIES, CUSTOM
    }

    private static final Set<Class<?>> TURNING = Set.of(Direction.class, Direction.Axis.class, FrontAndTop.class,
            AttachFace.class, Half.class);
    private static final Set<Class<?>> SHAPING = Set.of(SlabType.class, DoubleBlockHalf.class, BedPart.class);

    static final Match BLOCK = new Match(Mode.BLOCK, List.of(), null);
    static final Match ORIENTATION = new Match(Mode.ORIENTATION, List.of(), null);
    static final Match ALL = new Match(Mode.ALL, List.of(), null);

    private final Mode mode;
    private final List<Property<?>> properties;
    @Nullable
    private final Predicate<BlockState> custom;

    private Match(Mode mode, List<Property<?>> properties, @Nullable Predicate<BlockState> custom) {
        this.mode = mode;
        this.properties = List.copyOf(properties);
        this.custom = custom;
    }

    static Match properties(Property<?>... properties) {
        return new Match(Mode.PROPERTIES, List.of(properties), null);
    }

    static Match custom(Predicate<BlockState> test) {
        return new Match(Mode.CUSTOM, List.of(), Objects.requireNonNull(test));
    }

    boolean test(BlockState expected, BlockState actual) {
        if (custom != null) {
            return custom.test(actual);
        }
        return actual.is(expected.getBlock()) && differing(expected, actual).isEmpty();
    }

    List<Property<?>> differing(BlockState expected, BlockState actual) {
        List<Property<?>> out = new ArrayList<>();
        if (mode == Mode.BLOCK || mode == Mode.CUSTOM) {
            return out;
        }
        for (Property<?> property : expected.getProperties()) {
            if (checks(property) && actual.hasProperty(property)
                    && !Objects.equals(expected.getValue(property), actual.getValue(property))) {
                out.add(property);
            }
        }
        return out;
    }

    private boolean checks(Property<?> property) {
        return switch (mode) {
            case BLOCK, CUSTOM -> false;
            case ALL -> true;
            case PROPERTIES -> properties.contains(property);
            case ORIENTATION -> turns(property) || SHAPING.contains(property.getValueClass());
        };
    }

    static boolean turns(Property<?> property) {
        return TURNING.contains(property.getValueClass()) || property == BlockStateProperties.ROTATION_16;
    }
}
