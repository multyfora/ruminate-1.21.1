package net.multyfora.ruminate;

import java.util.Locale;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class RuminateConfig {

    public enum Mode {
        FULL, MINIMAL, OFF;

        public Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public String key() {
            return "ruminate.mode." + name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Palette {
        STANDARD, COLORBLIND
    }

    static final int COLORBLIND_ALERT = 0xFF8A3D;
    static final int COLORBLIND_DONE = 0x5AB4F0;
    static final int COLORBLIND_WRONG = 0xF5E15A;

    static final ModConfigSpec SPEC;
    static final ModConfigSpec.EnumValue<Mode> MODE;
    static final ModConfigSpec.DoubleValue GHOST_OPACITY;
    static final ModConfigSpec.DoubleValue OUTLINE_OPACITY;
    static final ModConfigSpec.DoubleValue LABEL_SCALE;
    static final ModConfigSpec.IntValue MAX_LABELS;
    static final ModConfigSpec.EnumValue<Palette> PALETTE;
    static final ModConfigSpec.BooleanValue THROUGH_WALLS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        MODE = builder.comment("FULL shows everything, MINIMAL hides ghost models and labels, OFF hides all hints")
                .defineEnum("mode", Mode.FULL);
        GHOST_OPACITY = builder.comment("Multiplier for the opacity of ghost blocks, items and fluids")
                .defineInRange("ghostOpacity", 1.0D, 0.0D, 2.0D);
        OUTLINE_OPACITY = builder.comment("Multiplier for the opacity of outlines, arrows and paths")
                .defineInRange("outlineOpacity", 1.0D, 0.0D, 2.0D);
        LABEL_SCALE = builder.comment("Size of floating labels")
                .defineInRange("labelScale", 1.0D, 0.5D, 2.5D);
        MAX_LABELS = builder.comment("Most labels drawn at once, nearest first")
                .defineInRange("maxLabels", 8, 0, 64);
        PALETTE = builder.comment("COLORBLIND swaps the red, green and amber state colours for orange, blue and yellow")
                .defineEnum("palette", Palette.STANDARD);
        THROUGH_WALLS = builder.comment("Draw faint outlines of hints hidden behind blocks, and keep their labels")
                .define("throughWalls", false);
        SPEC = builder.build();
    }

    private RuminateConfig() {
    }

    public static Mode mode() {
        return SPEC.isLoaded() ? MODE.get() : Mode.FULL;
    }

    public static void mode(Mode mode) {
        if (SPEC.isLoaded()) {
            MODE.set(mode);
            MODE.save();
        }
    }

    static float ghostOpacity() {
        return SPEC.isLoaded() ? GHOST_OPACITY.get().floatValue() : 1.0F;
    }

    static float outlineOpacity() {
        return SPEC.isLoaded() ? OUTLINE_OPACITY.get().floatValue() : 1.0F;
    }

    static float labelScale() {
        return SPEC.isLoaded() ? LABEL_SCALE.get().floatValue() : 1.0F;
    }

    static int maxLabels() {
        return SPEC.isLoaded() ? MAX_LABELS.get() : 8;
    }

    static boolean throughWalls() {
        return SPEC.isLoaded() && THROUGH_WALLS.get();
    }

    static boolean colorblind() {
        return SPEC.isLoaded() && PALETTE.get() == Palette.COLORBLIND;
    }

    static int alertColor() {
        return colorblind() ? COLORBLIND_ALERT : Hint.ALERT;
    }

    static int doneColor() {
        return colorblind() ? COLORBLIND_DONE : Hint.DONE;
    }

    static int wrongColor() {
        return colorblind() ? COLORBLIND_WRONG : Hint.WRONG;
    }
}
