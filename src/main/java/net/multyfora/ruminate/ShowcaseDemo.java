package net.multyfora.ruminate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = Ruminate.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ShowcaseDemo {

    private static final int Y = -60;

    private ShowcaseDemo() {
    }

    private static BlockPos p(int x, int z) {
        return new BlockPos(x, Y, z);
    }

    private static Vec3 v(double x, double dy, double z) {
        return new Vec3(x, Y + dy, z);
    }

    @SubscribeEvent
    public static void onSetup(FMLClientSetupEvent event) {
        Blueprint pad = Blueprint.builder()
                .fill(new BlockPos(0, 0, 0), new BlockPos(2, 0, 2), Blocks.BRICKS.defaultBlockState())
                .step()
                .block(1, 1, 1, Blocks.BLAST_FURNACE.defaultBlockState())
                .build();
        Ruminate.register(ResourceLocation.fromNamespaceAndPath(Ruminate.MOD_ID, "showcase"), hints -> {
            hints.add(Hint.place(p(7, 0), Blocks.HOPPER.defaultBlockState())
                    .color(0x5A9DF0)
                    .label(Component.literal("Fuel in"), Component.literal("Place a hopper"))
                    .arrows(Direction.DOWN)
                    .labelAbove(0.3));
            hints.add(Hint.place(p(4, 0),
                    Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.NORTH))
                    .label(Component.literal("Furnace"), Component.literal("Something is in the way"))
                    .labelAbove(1.5));
            hints.add(Hint.place(p(1, 0),
                    Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING, Direction.NORTH))
                    .label(Component.literal("Furnace"), Component.literal("Turn it to face you"))
                    .labelAbove(0.3));
            hints.add(Hint.fluid(p(-2, 0), Fluids.WATER)
                    .color(0x4FA3FF)
                    .label(Component.literal("Water source"))
                    .labelAbove(1.5));
            hints.add(Hint.item(p(-5, 0), new ItemStack(Items.DIAMOND))
                    .itemScale(1.4F)
                    .color(0x6FE8E0)
                    .label(Component.literal("Insert"), Component.literal("1x Diamond"))
                    .icon(Icon.RIGHT_CLICK)
                    .labelAbove(0.3));
            hints.add(Hint.box(p(-8, 0))
                    .blocked()
                    .label(Component.literal("Keep clear"))
                    .labelAbove(1.5));
            hints.add(Hint.player(p(7, 6)).entity(EntityGhost.player()
                    .walking()
                    .swinging(20)
                    .facing(Direction.NORTH)
                    .holding(new ItemStack(Items.DIAMOND_PICKAXE)))
                    .color(0xC4D6E6)
                    .label(Component.literal("Mine here")));
            hints.add(pad.show(p(2, 5))
                    .label(Component.literal("Smelter"))
                    .color(0xF0A05A)
                    .outline());
            hints.add(Hint.entity(p(-1, 6), EntityGhost.of(EntityType.CAMEL).facePlayer())
                    .color(0xE8C07A)
                    .label(Component.literal("Ride it here")));
            hints.add(Hint.pointAt(p(-5, 6), Direction.UP)
                    .color(0xFF6B5E)
                    .label(Component.literal("Pull the lever"))
                    .icon(Icon.REDSTONE));
            hints.add(Hint.link(v(-4.5, 0.3, 6.5), v(-7.5, 0.5, 6.5), 1.8)
                    .color(0xFF4A4A));
            hints.add(Hint.icon(v(-7.5, 1.9, 6.5), Icon.REDSTONE_OFF).color(0xF2B54A));
            hints.add(Hint.route(p(8, 3), p(0, 3), p(0, 2), p(-8, 2)).color(0xF2E05A));
            hints.add(Hint.arrow(v(9.6, 1.6, -0.6), v(8.2, 0.9, 0.2)).color(0x5A9DF0));
        }).range(40).labelRange(40);
    }
}
