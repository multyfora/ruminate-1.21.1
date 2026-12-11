package net.multyfora.ruminate;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public interface Hints {

    ClientLevel level();

    LocalPlayer player();

    Vec3 eye();

    default ItemStack heldItem() {
        return player().getMainHandItem();
    }

    default BlockState blockAt(BlockPos pos) {
        return level().getBlockState(pos);
    }

    default boolean isFree(BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        return state.isAir() || state.canBeReplaced();
    }

    boolean claim(Object key);

    void add(Hint hint);

    default void add(Hint.Builder hint) {
        add(hint.build());
    }

    default Blueprint.Progress add(Blueprint.View blueprint) {
        return blueprint.addTo(this);
    }
}
