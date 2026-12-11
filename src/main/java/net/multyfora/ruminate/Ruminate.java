package net.multyfora.ruminate;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class Ruminate {

    public static final String MOD_ID = "ruminate";

    static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

    private Ruminate() {
    }

    public static Source register(ResourceLocation id, HintSource hints) {
        return add(new Source(id, null, hints, null));
    }

    @SuppressWarnings("unchecked")
    public static <T extends BlockEntity> Source register(ResourceLocation id, Class<T> type,
            BlockEntityHintSource<? super T> hints) {
        return add(new Source(id, type, null, (BlockEntityHintSource<BlockEntity>) hints));
    }

    public static void unregister(ResourceLocation id) {
        SOURCES.removeIf(source -> source.id().equals(id));
    }

    private static Source add(Source source) {
        unregister(source.id());
        SOURCES.add(source);
        return source;
    }
}
