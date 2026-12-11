package net.multyfora.ruminate;

import net.minecraft.world.level.block.entity.BlockEntity;

@FunctionalInterface
public interface BlockEntityHintSource<T extends BlockEntity> {

    void collect(T blockEntity, Hints hints);
}
