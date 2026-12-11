package net.multyfora.ruminate;

import org.jetbrains.annotations.Nullable;

final class Slot {

    Hint hint;
    Source source;
    @Nullable
    Puppet puppet;
    boolean wanted;
    float fade;
    float prevFade;
    float done = -1.0F;
    float prevDone = -1.0F;
    boolean inSight = true;
    float sight = 1.0F;
    float prevSight = 1.0F;

    Slot(Hint hint, Source source) {
        this.hint = hint;
        this.source = source;
    }

    boolean finishing() {
        return done >= 0.0F;
    }

    void finish() {
        done = 0.0F;
        prevDone = 0.0F;
    }
}
