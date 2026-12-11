package net.multyfora.ruminate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Hint {

    public static final int ALERT = 0xFF6B5E;
    public static final int DONE = 0x8FE38A;
    public static final int NEUTRAL = 0xC4D6E6;
    public static final int WRONG = 0xF2B54A;

    private static final double LABEL_GAP = 0.22D;
    private static final double POINTER_LENGTH = 0.8D;
    private static final double POINTER_GAP = 0.16D;
    private static final double FACING_LENGTH = 0.8D;
    private static final double FACING_LIFT = 0.14D;
    private static final double ICON_SIZE = 0.5D;
    private static final int LINK_STEPS = 20;

    public record Part(Supplier<BakedModel> model, Quaternionfc rotation) {

        public Part {
            Objects.requireNonNull(model);
            rotation = new Quaternionf(rotation);
        }

        public static Part of(Supplier<BakedModel> model) {
            return new Part(model, new Quaternionf());
        }
    }

    public record Pointer(Vec3 tip, Vec3 direction, double length) {

        public Pointer {
            Objects.requireNonNull(tip);
            if (direction.lengthSqr() < 1.0E-8D) {
                throw new IllegalArgumentException("A pointer needs a direction");
            }
            if (!(length > 0.0D)) {
                throw new IllegalArgumentException("A pointer needs a positive length");
            }
            direction = direction.normalize();
        }

        public static Pointer between(Vec3 from, Vec3 to) {
            return new Pointer(to, to.subtract(from), from.distanceTo(to));
        }

        public Vec3 tail() {
            return tip.subtract(direction.scale(length));
        }
    }

    enum Wrong {
        NONE, ORIENTATION, STATE
    }

    private enum LabelMode {
        ABOVE, BESIDE, AT
    }

    private record Aim(Direction side, double length, double gap) {
    }

    private final Builder source;
    private final String kind;
    @Nullable
    private final String id;
    private final BlockPos pos;
    private final AABB box;
    private final Frame frame;
    private final int color;
    private final List<Component> label;
    private final Vec3 labelAnchor;
    private final boolean beside;
    @Nullable
    private final BlockState ghost;
    @Nullable
    private final Fluid fluid;
    private final ItemStack item;
    private final Vec3 itemAt;
    private final float itemScale;
    @Nullable
    private final EntityGhost entity;
    private final Vec3 entityAt;
    private final List<Part> parts;
    @Nullable
    private final Direction arrows;
    private final List<Pointer> pointers;
    private final List<Vec3> path;
    @Nullable
    private final Icon icon;
    @Nullable
    private final Vec3 iconAt;
    private final double iconSize;
    private final Direction.Axis spinAxis;
    private final float spin;
    private final boolean alert;
    private final boolean blocked;
    private final Wrong wrong;
    @Nullable
    private final Boolean done;
    private final boolean place;
    private final Match match;
    private final AABB renderBounds;

    private Hint(Builder builder) {
        source = builder.copy();
        kind = builder.kind;
        id = builder.id;
        box = builder.box;
        pos = builder.pos != null ? builder.pos : BlockPos.containing(box.getCenter());
        blocked = builder.blocked;
        wrong = blocked ? Wrong.NONE : builder.wrong;
        if (builder.frame != null) {
            frame = builder.frame;
        } else if (blocked) {
            frame = Frame.filledBox(box.inflate(1.0D / 32.0D));
        } else {
            frame = Frame.box(box.deflate(1.0D / 64.0D));
        }
        color = builder.color;
        ghost = builder.ghost;
        fluid = builder.fluid;
        match = builder.match;
        List<Component> lines = new ArrayList<>(builder.label);
        if (wrong != Wrong.NONE) {
            Component warning = Component.translatable(wrong == Wrong.ORIENTATION
                    ? "ruminate.hint.wrong_orientation" : "ruminate.hint.wrong_state");
            lines.add(warning);
        }
        label = List.copyOf(lines);
        Vec3 centre = box.getCenter();
        beside = builder.labelMode == LabelMode.BESIDE;
        labelAnchor = switch (builder.labelMode) {
            case ABOVE -> centre.add(0.0D, box.getYsize() / 2.0D + builder.labelGap, 0.0D);
            case BESIDE -> centre;
            case AT -> builder.labelAt;
        };
        item = builder.item;
        itemAt = builder.itemAt != null ? builder.itemAt : centre;
        itemScale = builder.itemScale;
        entity = builder.entity;
        entityAt = builder.entityAt != null ? builder.entityAt : new Vec3(centre.x, box.minY, centre.z);
        parts = List.copyOf(builder.parts);
        arrows = builder.arrows;
        List<Pointer> aimed = new ArrayList<>(builder.pointers);
        for (Aim aim : builder.aims) {
            Vec3 normal = Vec3.atLowerCornerOf(aim.side().getNormal());
            Vec3 face = new Vec3(
                    normal.x > 0 ? box.maxX : normal.x < 0 ? box.minX : centre.x,
                    normal.y > 0 ? box.maxY : normal.y < 0 ? box.minY : centre.y,
                    normal.z > 0 ? box.maxZ : normal.z < 0 ? box.minZ : centre.z);
            aimed.add(new Pointer(face.add(normal.scale(aim.gap())), normal.reverse(), aim.length()));
        }
        if (wrong != Wrong.NONE && ghost != null) {
            aimed.addAll(facing(ghost, box));
        }
        pointers = List.copyOf(aimed);
        path = List.copyOf(builder.path);
        icon = builder.icon;
        iconAt = builder.iconAt != null ? builder.iconAt
                : icon != null && label.isEmpty() ? labelAnchor.add(0.0D, builder.iconSize / 2.0D, 0.0D) : null;
        iconSize = builder.iconSize;
        spinAxis = builder.spinAxis;
        spin = builder.spin;
        alert = builder.alert;
        done = builder.done;
        place = builder.place;
        renderBounds = measure();
    }

    public static Builder place(BlockPos pos, BlockState state) {
        return new Builder("place", new AABB(pos)).at(pos).ghost(state).placement(true);
    }

    public static Builder ghost(BlockPos pos, BlockState state) {
        return new Builder("ghost", new AABB(pos)).at(pos).ghost(state);
    }

    public static Builder fluid(BlockPos pos, Fluid fluid) {
        return new Builder("fluid", new AABB(pos)).at(pos).fluid(fluid).placement(true);
    }

    public static Builder item(BlockPos pos, ItemStack stack) {
        return new Builder("item", new AABB(pos)).at(pos).item(stack);
    }

    public static Builder item(Vec3 at, ItemStack stack) {
        return new Builder("item", AABB.ofSize(at, 0.5D, 0.5D, 0.5D)).noFrame().item(stack, at);
    }

    public static Builder entity(Vec3 feet, EntityGhost ghost) {
        return new Builder("entity", ghost.dimensions().makeBoundingBox(feet)).noFrame().entity(ghost, feet);
    }

    public static Builder entity(BlockPos pos, EntityGhost ghost) {
        return entity(Vec3.atBottomCenterOf(pos), ghost).at(pos);
    }

    public static Builder entity(Vec3 feet, EntityType<?> type) {
        return entity(feet, EntityGhost.of(type));
    }

    public static Builder entity(BlockPos pos, EntityType<?> type) {
        return entity(pos, EntityGhost.of(type));
    }

    public static Builder player(Vec3 feet) {
        return entity(feet, EntityGhost.player());
    }

    public static Builder player(BlockPos pos) {
        return entity(pos, EntityGhost.player());
    }

    public static Builder box(BlockPos pos) {
        return new Builder("box", new AABB(pos)).at(pos);
    }

    public static Builder box(AABB box) {
        return new Builder("box", box);
    }

    public static Builder outline(Frame frame) {
        return new Builder("outline", frame.bounds()).frame(frame);
    }

    public static Builder arrow(Vec3 from, Vec3 to) {
        return new Builder("arrow", new AABB(from, to).inflate(0.15D)).noFrame().pointer(from, to);
    }

    public static Builder pointAt(BlockPos target, Direction side) {
        return new Builder("arrow", new AABB(target)).at(target).noFrame().pointer(side);
    }

    public static Builder icon(Vec3 at, Icon icon) {
        return new Builder("icon", AABB.ofSize(at, ICON_SIZE, ICON_SIZE, ICON_SIZE)).noFrame().icon(icon).iconAt(at);
    }

    public static Builder icon(BlockPos pos, Icon icon) {
        return icon(Vec3.atCenterOf(pos), icon).at(pos);
    }

    public static Builder path(Vec3... points) {
        return path(List.of(points));
    }

    public static Builder path(List<Vec3> points) {
        if (points.size() < 2) {
            throw new IllegalArgumentException("A path needs at least two points");
        }
        AABB bounds = new AABB(points.get(0), points.get(0));
        for (Vec3 point : points) {
            bounds = bounds.minmax(new AABB(point, point));
        }
        Builder builder = new Builder("path", bounds.inflate(0.1D)).noFrame();
        builder.path.addAll(points);
        return builder;
    }

    public static Builder route(BlockPos... blocks) {
        List<Vec3> points = new ArrayList<>(blocks.length);
        for (BlockPos block : blocks) {
            points.add(Vec3.atCenterOf(block));
        }
        return path(points).at(blocks[0]);
    }

    public static Builder link(Vec3 from, Vec3 to) {
        return link(from, to, Math.min(2.0D, from.distanceTo(to) * 0.25D));
    }

    public static Builder link(Vec3 from, Vec3 to, double lift) {
        Vec3 control = from.add(to).scale(0.5D).add(0.0D, lift * 2.0D, 0.0D);
        List<Vec3> points = new ArrayList<>(LINK_STEPS + 1);
        for (int i = 0; i <= LINK_STEPS; i++) {
            double t = i / (double) LINK_STEPS;
            double u = 1.0D - t;
            points.add(from.scale(u * u).add(control.scale(2.0D * u * t)).add(to.scale(t * t)));
        }
        return path(points);
    }

    private static List<Pointer> facing(BlockState state, AABB box) {
        List<Pointer> out = new ArrayList<>();
        Vec3 above = new Vec3(box.getCenter().x, box.maxY + FACING_LIFT, box.getCenter().z);
        for (Property<?> property : state.getProperties()) {
            Object value = state.getValue(property);
            if (value instanceof Direction direction) {
                out.add(facing(above, direction, FACING_LENGTH, FACING_LENGTH * 0.55D));
                return out;
            }
            if (value instanceof Direction.Axis axis) {
                if (axis == Direction.Axis.Y) {
                    out.add(facing(above, Direction.UP, FACING_LENGTH, 0.0D));
                } else {
                    double half = FACING_LENGTH / 2.0D;
                    for (Direction.AxisDirection sign : Direction.AxisDirection.values()) {
                        out.add(facing(above, Direction.fromAxisAndDirection(axis, sign), half, half + 0.05D));
                    }
                }
                return out;
            }
        }
        return out;
    }

    private static Pointer facing(Vec3 above, Direction direction, double length, double reach) {
        Vec3 normal = Vec3.atLowerCornerOf(direction.getNormal());
        return switch (direction) {
            case UP -> new Pointer(above.add(0.0D, length, 0.0D), normal, length);
            case DOWN -> new Pointer(above, normal, length);
            default -> new Pointer(above.add(normal.scale(reach)), normal, length);
        };
    }

    private AABB measure() {
        AABB bounds = box;
        bounds = bounds.minmax(new AABB(labelAnchor, labelAnchor));
        for (Pointer pointer : pointers) {
            bounds = bounds.minmax(new AABB(pointer.tip(), pointer.tail()));
        }
        for (Vec3 point : path) {
            bounds = bounds.minmax(new AABB(point, point));
        }
        if (iconAt != null) {
            bounds = bounds.minmax(AABB.ofSize(iconAt, iconSize, iconSize, iconSize));
        }
        if (!item.isEmpty()) {
            bounds = bounds.minmax(AABB.ofSize(itemAt, 1.0D, 1.0D, 1.0D));
        }
        if (entity != null) {
            bounds = bounds.minmax(entity.dimensions().makeBoundingBox(entityAt).inflate(0.5D));
        }
        return bounds.inflate(0.5D);
    }

    public Builder toBuilder() {
        return source.copy();
    }

    public String kind() {
        return kind;
    }

    @Nullable
    public String id() {
        return id;
    }

    public BlockPos pos() {
        return pos;
    }

    public AABB box() {
        return box;
    }

    public Vec3 centre() {
        return box.getCenter();
    }

    public Frame frame() {
        return frame;
    }

    public int color() {
        return color;
    }

    public int edgeColor() {
        if (alert || blocked) {
            return RuminateConfig.alertColor();
        }
        return wrong != Wrong.NONE ? RuminateConfig.wrongColor() : color;
    }

    public List<Component> label() {
        return label;
    }

    public boolean labelled() {
        return !label.isEmpty();
    }

    public Vec3 labelAnchor() {
        return labelAnchor;
    }

    public boolean labelBeside() {
        return beside;
    }

    @Nullable
    public BlockState ghost() {
        return ghost;
    }

    @Nullable
    public Fluid fluid() {
        return fluid;
    }

    public ItemStack item() {
        return item;
    }

    public Vec3 itemAt() {
        return itemAt;
    }

    public float itemScale() {
        return itemScale;
    }

    @Nullable
    public EntityGhost entity() {
        return entity;
    }

    public Vec3 entityAt() {
        return entityAt;
    }

    public List<Part> parts() {
        return parts;
    }

    public boolean showsModel() {
        return !blocked && (ghost != null || !parts.isEmpty() || fluid != null || !item.isEmpty() || entity != null);
    }

    @Nullable
    public Direction arrows() {
        return blocked ? null : arrows;
    }

    public List<Pointer> pointers() {
        return pointers;
    }

    public List<Vec3> path() {
        return path;
    }

    @Nullable
    public Icon icon() {
        return icon;
    }

    @Nullable
    public Vec3 iconAt() {
        return iconAt;
    }

    public boolean iconInLabel() {
        return icon != null && iconAt == null;
    }

    public double iconSize() {
        return iconSize;
    }

    public Direction.Axis spinAxis() {
        return spinAxis;
    }

    public float spin() {
        return spin;
    }

    public boolean alert() {
        return alert;
    }

    public boolean blocked() {
        return blocked;
    }

    public boolean wrong() {
        return wrong != Wrong.NONE;
    }

    public boolean alerting() {
        return alert || blocked || wrong != Wrong.NONE;
    }

    public boolean done() {
        return Boolean.TRUE.equals(done);
    }

    public boolean decidesDone() {
        return done != null;
    }

    public boolean placement() {
        return place;
    }

    public AABB renderBounds() {
        return renderBounds;
    }

    public double distanceTo(Vec3 point) {
        if (path.isEmpty()) {
            return centre().distanceTo(point);
        }
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i + 1 < path.size(); i++) {
            best = Math.min(best, segmentDistance(point, path.get(i), path.get(i + 1)));
        }
        return best;
    }

    private static double segmentDistance(Vec3 point, Vec3 a, Vec3 b) {
        Vec3 along = b.subtract(a);
        double length = along.lengthSqr();
        if (length < 1.0E-9D) {
            return point.distanceTo(a);
        }
        double t = Math.clamp(point.subtract(a).dot(along) / length, 0.0D, 1.0D);
        return point.distanceTo(a.add(along.scale(t)));
    }

    public boolean satisfiedBy(BlockGetter level) {
        if (fluid != null) {
            FluidState there = level.getFluidState(pos);
            return there.isSource() && there.getType().isSame(fluid);
        }
        return ghost != null && match.test(ghost, level.getBlockState(pos));
    }

    Hint resolve(BlockGetter level) {
        if (!place || blocked || done()) {
            return this;
        }
        if (ghost == null && fluid == null) {
            return this;
        }
        boolean satisfied = satisfiedBy(level);
        if (satisfied && !decidesDone()) {
            return toBuilder().done(true).build();
        }
        if (satisfied) {
            return this;
        }
        BlockState there = level.getBlockState(pos);
        if (ghost != null && there.is(ghost.getBlock())) {
            boolean turned = match.differing(ghost, there).stream().anyMatch(Match::turns);
            Builder builder = toBuilder();
            builder.wrong = turned ? Wrong.ORIENTATION : Wrong.STATE;
            return builder.build();
        }
        if (!there.isAir() && !there.canBeReplaced()) {
            return toBuilder().blocked().build();
        }
        return this;
    }

    public static final class Builder {

        private final String kind;
        @Nullable
        private String id;
        @Nullable
        private BlockPos pos;
        private AABB box;
        @Nullable
        private Frame frame;
        private int color = NEUTRAL;
        private final List<Component> label = new ArrayList<>();
        private LabelMode labelMode = LabelMode.ABOVE;
        private double labelGap = LABEL_GAP;
        private Vec3 labelAt = Vec3.ZERO;
        @Nullable
        private BlockState ghost;
        @Nullable
        private Fluid fluid;
        private ItemStack item = ItemStack.EMPTY;
        @Nullable
        private Vec3 itemAt;
        private float itemScale = 1.0F;
        @Nullable
        private EntityGhost entity;
        @Nullable
        private Vec3 entityAt;
        private final List<Part> parts = new ArrayList<>();
        @Nullable
        private Direction arrows;
        private final List<Pointer> pointers = new ArrayList<>();
        private final List<Aim> aims = new ArrayList<>();
        private final List<Vec3> path = new ArrayList<>();
        @Nullable
        private Icon icon;
        @Nullable
        private Vec3 iconAt;
        private double iconSize = ICON_SIZE;
        private Direction.Axis spinAxis = Direction.Axis.Y;
        private float spin;
        private boolean alert;
        private boolean blocked;
        private Wrong wrong = Wrong.NONE;
        @Nullable
        private Boolean done;
        private boolean place;
        private Match match = Match.ORIENTATION;

        private Builder(String kind, AABB box) {
            this.kind = kind;
            this.box = box;
        }

        private Builder copy() {
            Builder copy = new Builder(kind, box);
            copy.id = id;
            copy.pos = pos;
            copy.frame = frame;
            copy.color = color;
            copy.label.addAll(label);
            copy.labelMode = labelMode;
            copy.labelGap = labelGap;
            copy.labelAt = labelAt;
            copy.ghost = ghost;
            copy.fluid = fluid;
            copy.item = item;
            copy.itemAt = itemAt;
            copy.itemScale = itemScale;
            copy.entity = entity;
            copy.entityAt = entityAt;
            copy.parts.addAll(parts);
            copy.arrows = arrows;
            copy.pointers.addAll(pointers);
            copy.aims.addAll(aims);
            copy.path.addAll(path);
            copy.icon = icon;
            copy.iconAt = iconAt;
            copy.iconSize = iconSize;
            copy.spinAxis = spinAxis;
            copy.spin = spin;
            copy.alert = alert;
            copy.blocked = blocked;
            copy.wrong = wrong;
            copy.done = done;
            copy.place = place;
            copy.match = match;
            return copy;
        }

        public Builder id(String id) {
            this.id = Objects.requireNonNull(id);
            return this;
        }

        public Builder at(BlockPos pos) {
            this.pos = pos.immutable();
            return this;
        }

        public Builder box(AABB box) {
            this.box = Objects.requireNonNull(box);
            return this;
        }

        public Builder frame(Frame frame) {
            this.frame = Objects.requireNonNull(frame);
            return this;
        }

        public Builder noFrame() {
            return frame(Frame.NONE);
        }

        public Builder color(int rgb) {
            color = rgb & 0xFFFFFF;
            return this;
        }

        public Builder label(Component title, Component... details) {
            label.clear();
            label.add(Objects.requireNonNull(title));
            for (Component detail : details) {
                if (detail != null) {
                    label.add(detail);
                }
            }
            return this;
        }

        public Builder noLabel() {
            label.clear();
            return this;
        }

        public Builder labelAbove() {
            return labelAbove(LABEL_GAP);
        }

        public Builder labelAbove(double gap) {
            labelMode = LabelMode.ABOVE;
            labelGap = gap;
            return this;
        }

        public Builder labelBeside() {
            labelMode = LabelMode.BESIDE;
            return this;
        }

        public Builder labelAt(Vec3 point) {
            labelMode = LabelMode.AT;
            labelAt = Objects.requireNonNull(point);
            return this;
        }

        public Builder ghost(@Nullable BlockState state) {
            ghost = state;
            return this;
        }

        public Builder fluid(@Nullable Fluid fluid) {
            this.fluid = fluid instanceof FlowingFluid flowing ? flowing.getSource() : fluid;
            return this;
        }

        public Builder item(ItemStack stack) {
            item = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
            return this;
        }

        public Builder item(ItemStack stack, Vec3 at) {
            itemAt = Objects.requireNonNull(at);
            return item(stack);
        }

        public Builder itemScale(float scale) {
            itemScale = Math.max(0.05F, scale);
            return this;
        }

        public Builder entity(@Nullable EntityGhost ghost) {
            entity = ghost;
            return this;
        }

        public Builder entity(EntityGhost ghost, Vec3 feet) {
            entityAt = Objects.requireNonNull(feet);
            return entity(Objects.requireNonNull(ghost));
        }

        public Builder part(Supplier<BakedModel> model) {
            parts.add(Part.of(model));
            return this;
        }

        public Builder part(Supplier<BakedModel> model, Quaternionfc rotation) {
            parts.add(new Part(model, rotation));
            return this;
        }

        public Builder arrows(@Nullable Direction direction) {
            arrows = direction;
            return this;
        }

        public Builder pointer(Direction side) {
            return pointer(side, POINTER_LENGTH);
        }

        public Builder pointer(Direction side, double length) {
            aims.add(new Aim(Objects.requireNonNull(side), length, POINTER_GAP));
            return this;
        }

        public Builder pointer(Vec3 from, Vec3 to) {
            pointers.add(Pointer.between(from, to));
            return this;
        }

        public Builder pointer(Pointer pointer) {
            pointers.add(Objects.requireNonNull(pointer));
            return this;
        }

        public Builder noPointers() {
            pointers.clear();
            aims.clear();
            return this;
        }

        public Builder icon(Icon icon) {
            this.icon = Objects.requireNonNull(icon);
            return this;
        }

        public Builder icon(Icon icon, double size) {
            iconSize = Math.max(0.05D, size);
            return icon(icon);
        }

        public Builder iconAt(Vec3 at) {
            iconAt = Objects.requireNonNull(at);
            return this;
        }

        public Builder spin(Direction.Axis axis, float radiansPerSecond) {
            spinAxis = Objects.requireNonNull(axis);
            spin = radiansPerSecond;
            return this;
        }

        public Builder alert() {
            return alert(true);
        }

        public Builder alert(boolean alert) {
            this.alert = alert;
            return this;
        }

        public Builder blocked() {
            return blocked(true);
        }

        public Builder blocked(boolean blocked) {
            this.blocked = blocked;
            return this;
        }

        public Builder done() {
            return done(true);
        }

        public Builder done(boolean done) {
            this.done = done;
            return this;
        }

        public Builder placement(boolean place) {
            this.place = place;
            return this;
        }

        public Builder matchBlock() {
            match = Match.BLOCK;
            return this;
        }

        public Builder matchOrientation() {
            match = Match.ORIENTATION;
            return this;
        }

        public Builder matchAll() {
            match = Match.ALL;
            return this;
        }

        public Builder matchProperties(Property<?>... properties) {
            match = Match.properties(properties);
            return this;
        }

        public Builder matches(Predicate<BlockState> test) {
            match = Match.custom(test);
            return this;
        }

        Builder match(Match match) {
            this.match = Objects.requireNonNull(match);
            return this;
        }

        public Hint build() {
            return new Hint(this);
        }
    }
}
