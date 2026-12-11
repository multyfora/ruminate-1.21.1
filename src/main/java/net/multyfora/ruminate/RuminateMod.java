package net.multyfora.ruminate;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(Ruminate.MOD_ID)
public final class RuminateMod {

    public RuminateMod(IEventBus modBus, ModContainer container, Dist dist) {
        container.registerConfig(ModConfig.Type.CLIENT, RuminateConfig.SPEC);
        if (dist.isClient()) {
            RuminateClient.init(modBus, container);
        }
    }
}
