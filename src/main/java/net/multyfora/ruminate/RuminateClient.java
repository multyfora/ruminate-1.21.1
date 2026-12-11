package net.multyfora.ruminate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.util.TriState;

@EventBusSubscriber(modid = Ruminate.MOD_ID, value = Dist.CLIENT)
public final class RuminateClient {

    static final KeyMapping CYCLE_MODE = new KeyMapping("key.ruminate.cycle_mode", KeyConflictContext.IN_GAME,
            InputConstants.UNKNOWN, "key.categories.ruminate");

    private RuminateClient() {
    }

    static void init(IEventBus modBus, ModContainer container) {
        modBus.addListener(RegisterKeyMappingsEvent.class, event -> event.register(CYCLE_MODE));
        modBus.addListener(RegisterClientReloadListenersEvent.class, event -> event
                .registerReloadListener((ResourceManagerReloadListener) manager -> Blueprint.forgetLoaded()));
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        while (CYCLE_MODE.consumeClick()) {
            switchMode(RuminateConfig.mode().next());
        }
        Tracker.tick();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            Renderer.render(event);
        }
    }

    @SubscribeEvent
    public static void onSound(PlaySoundEvent event) {
        if (Puppet.ticking()) {
            event.setSound(null);
        }
    }

    @SubscribeEvent
    public static void onNameTag(RenderNameTagEvent event) {
        if (event.getEntity() instanceof GhostPlayer) {
            event.setCanRender(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> mode = Commands.literal("mode");
        for (RuminateConfig.Mode value : RuminateConfig.Mode.values()) {
            mode.then(Commands.literal(value.name().toLowerCase(Locale.ROOT)).executes(context -> {
                switchMode(value);
                return 1;
            }));
        }
        event.getDispatcher().register(Commands.literal(Ruminate.MOD_ID)
                .then(Commands.literal("debug").executes(context -> report(context.getSource())))
                .then(mode));
    }

    private static void switchMode(RuminateConfig.Mode mode) {
        RuminateConfig.mode(mode);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.translatable("ruminate.mode.changed", Component.translatable(mode.key())), true);
        }
    }

    private static int report(CommandSourceStack source) {
        Map<Source, Integer> counts = new HashMap<>();
        int finishing = 0;
        for (Slot slot : Tracker.SLOTS.values()) {
            counts.merge(slot.source, 1, Integer::sum);
            if (slot.finishing()) {
                finishing++;
            }
        }
        send(source, Component.literal(String.format(Locale.ROOT,
                "Ruminate: mode %s, %d sources, %d hints shown (%d finishing), %d collected, refresh %.3f ms",
                RuminateConfig.mode(), Ruminate.SOURCES.size(), Tracker.SLOTS.size(), finishing, Tracker.collected,
                Tracker.refreshMillis)).withStyle(ChatFormatting.GOLD));
        for (Source watched : Ruminate.SOURCES) {
            String kind = watched.type != null
                    ? watched.type.getSimpleName() + ", " + watched.found.size() + " found"
                    : "global";
            String state = watched.failed ? "failing" : watched.wasVisible ? "visible" : "hidden";
            ChatFormatting tone = watched.failed ? ChatFormatting.RED
                    : watched.wasVisible ? ChatFormatting.GREEN : ChatFormatting.GRAY;
            send(source, Component.literal(" " + watched.id() + " (" + kind + "): ")
                    .append(Component.literal(state).withStyle(tone))
                    .append(", " + counts.getOrDefault(watched, 0) + " hints"));
        }
        Set<EntityType<?>> listed = new HashSet<>();
        for (Slot slot : Tracker.SLOTS.values()) {
            Entity ghost = slot.puppet != null ? slot.puppet.entity() : null;
            if (ghost == null || !listed.add(ghost.getType())) {
                continue;
            }
            List<String> names = slot.puppet.animationNames();
            send(source, Component.literal(" ghost " + EntityType.getKey(ghost.getType()) + ": ")
                    .append(Component.literal(names.isEmpty() ? "no named animations" : String.join(", ", names))
                            .withStyle(ChatFormatting.AQUA)));
        }
        return Ruminate.SOURCES.size();
    }

    private static void send(CommandSourceStack source, Component message) {
        source.sendSuccess(() -> message, false);
    }
}
