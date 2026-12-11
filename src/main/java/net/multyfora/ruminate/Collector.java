package net.multyfora.ruminate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

final class Collector implements Hints {

    record Entry(String key, Hint hint, Source source) {
    }

    final List<Entry> entries = new ArrayList<>();
    private final Set<Object> claimed = new HashSet<>();
    private final Map<String, Integer> repeats = new HashMap<>();
    private ClientLevel level;
    private LocalPlayer player;
    private Vec3 eye = Vec3.ZERO;
    Source source;

    void begin(ClientLevel level, LocalPlayer player, Vec3 eye) {
        this.level = level;
        this.player = player;
        this.eye = eye;
        entries.clear();
        claimed.clear();
        repeats.clear();
    }

    void end() {
        level = null;
        player = null;
        source = null;
    }

    @Override
    public ClientLevel level() {
        return level;
    }

    @Override
    public LocalPlayer player() {
        return player;
    }

    @Override
    public Vec3 eye() {
        return eye;
    }

    @Override
    public boolean claim(Object key) {
        return claimed.add(key);
    }

    @Override
    public void add(Hint hint) {
        if (hint == null || source == null) {
            return;
        }
        String base = source.id() + "|" + (hint.id() != null ? hint.id() : hint.kind()) + "@" + hint.pos().asLong();
        int count = repeats.merge(base, 1, Integer::sum);
        entries.add(new Entry(count == 1 ? base : base + "#" + count, hint, source));
    }
}
