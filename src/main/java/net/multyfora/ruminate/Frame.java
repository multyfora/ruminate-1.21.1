package net.multyfora.ruminate;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Frame {

    public static final Frame NONE = new Frame(List.of(), List.of(), List.of(), Vec3.ZERO);

    private final List<Vec3> lines;
    private final List<AABB> fills;
    private final List<List<Vec3>> sweep;
    private final Vec3 sweepStep;
    private final AABB bounds;

    private Frame(List<Vec3> lines, List<AABB> fills, List<List<Vec3>> sweep, Vec3 sweepStep) {
        this.lines = List.copyOf(lines);
        this.fills = List.copyOf(fills);
        List<List<Vec3>> rings = new ArrayList<>(sweep.size());
        for (List<Vec3> ring : sweep) {
            rings.add(List.copyOf(ring));
        }
        this.sweep = List.copyOf(rings);
        this.sweepStep = sweepStep;
        this.bounds = measure();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static Frame box(AABB box) {
        return builder().box(box).build();
    }

    public static Frame filledBox(AABB box) {
        return builder().box(box).fill(box).build();
    }

    public static List<Vec3> polygon(Vec3 centre, Vec3 right, Vec3 up, double... corners) {
        if (corners.length % 2 != 0) {
            throw new IllegalArgumentException("Corners come in (right, up) pairs");
        }
        List<Vec3> ring = new ArrayList<>(corners.length / 2);
        for (int i = 0; i < corners.length; i += 2) {
            ring.add(centre.add(right.scale(corners[i])).add(up.scale(corners[i + 1])));
        }
        return ring;
    }

    public List<Vec3> lines() {
        return lines;
    }

    public List<AABB> fills() {
        return fills;
    }

    public List<List<Vec3>> sweep() {
        return sweep;
    }

    public Vec3 sweepStep() {
        return sweepStep;
    }

    public AABB bounds() {
        return bounds;
    }

    public boolean isEmpty() {
        return lines.isEmpty() && fills.isEmpty() && sweep.isEmpty();
    }

    private AABB measure() {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        List<Vec3> points = new ArrayList<>(lines);
        for (AABB fill : fills) {
            points.add(fill.getMinPosition());
            points.add(fill.getMaxPosition());
        }
        sweep.forEach(points::addAll);
        for (Vec3 point : points) {
            minX = Math.min(minX, point.x);
            minY = Math.min(minY, point.y);
            minZ = Math.min(minZ, point.z);
            maxX = Math.max(maxX, point.x);
            maxY = Math.max(maxY, point.y);
            maxZ = Math.max(maxZ, point.z);
        }
        if (points.isEmpty()) {
            return new AABB(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static final class Builder {

        private final List<Vec3> lines = new ArrayList<>();
        private final List<AABB> fills = new ArrayList<>();
        private final List<List<Vec3>> sweep = new ArrayList<>();
        private Vec3 sweepStep = Vec3.ZERO;

        private Builder() {
        }

        public Builder line(Vec3 from, Vec3 to) {
            lines.add(from);
            lines.add(to);
            return this;
        }

        public Builder loop(List<Vec3> points) {
            for (int i = 0; i < points.size(); i++) {
                line(points.get(i), points.get((i + 1) % points.size()));
            }
            return this;
        }

        public Builder prism(List<Vec3> ring, Vec3 depth) {
            loop(ring);
            List<Vec3> far = new ArrayList<>(ring.size());
            for (Vec3 corner : ring) {
                far.add(corner.add(depth));
                line(corner, corner.add(depth));
            }
            return loop(far);
        }

        public Builder box(AABB box) {
            double[] xs = { box.minX, box.maxX };
            double[] ys = { box.minY, box.maxY };
            double[] zs = { box.minZ, box.maxZ };
            for (double y : ys) {
                for (double z : zs) {
                    line(new Vec3(box.minX, y, z), new Vec3(box.maxX, y, z));
                }
            }
            for (double x : xs) {
                for (double z : zs) {
                    line(new Vec3(x, box.minY, z), new Vec3(x, box.maxY, z));
                }
                for (double y : ys) {
                    line(new Vec3(x, y, box.minZ), new Vec3(x, y, box.maxZ));
                }
            }
            return this;
        }

        public Builder fill(AABB box) {
            fills.add(box);
            return this;
        }

        public Builder sweep(List<List<Vec3>> rings, Vec3 step) {
            sweep.clear();
            sweep.addAll(rings);
            sweepStep = step;
            return this;
        }

        public Frame build() {
            return new Frame(lines, fills, sweep, sweepStep);
        }
    }
}
