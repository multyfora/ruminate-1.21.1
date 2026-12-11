package net.multyfora.ruminate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

final class GhostBuffers {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> GLOWING = Set.of("eyes", "energy_swirl", "entity_translucent_emissive",
            "beacon_beam", "dragon_rays", "dragon_rays_depth", "breeze_wind", "glint", "glint_translucent",
            "entity_glint", "entity_glint_direct", "armor_entity_glint");
    private static final Map<RenderType, Optional<ResourceLocation>> TEXTURES = new WeakHashMap<>();
    private static final VertexConsumer NOWHERE = new Nowhere();
    private static Field state;
    private static Field textureState;
    private static Method cutoutTexture;
    private static boolean blind;

    private final Batch depth = new Batch();
    private final Batch color = new Batch();
    private final MultiBufferSource depthPass = type -> texture(type)
            .map(texture -> depth.getBuffer(RenderTypes.entityDepth(texture)))
            .orElse(NOWHERE);
    private final Tinted colorPass = new Tinted();

    MultiBufferSource depth() {
        return depthPass;
    }

    MultiBufferSource color(int rgb, float alpha) {
        colorPass.rgb = rgb;
        colorPass.alpha = alpha;
        return colorPass;
    }

    void flush() {
        depth.endBatch();
        color.endBatch();
    }

    private final class Tinted implements MultiBufferSource {

        private int rgb;
        private float alpha;

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            Optional<ResourceLocation> texture = texture(type);
            RenderType shown = texture.map(RenderTypes::entityGhost).orElse(type);
            return new TintedConsumer().prepare(color.getBuffer(shown), rgb, alpha, texture.isEmpty());
        }
    }

    private static final class Batch extends MultiBufferSource.BufferSource {

        Batch() {
            super(new ByteBufferBuilder(256), new LinkedHashMap<>());
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            fixedBuffers.computeIfAbsent(type, key -> new ByteBufferBuilder(key.bufferSize()));
            return super.getBuffer(type);
        }
    }

    private static Optional<ResourceLocation> texture(RenderType type) {
        if (type.format() != DefaultVertexFormat.NEW_ENTITY) {
            return Optional.empty();
        }
        return TEXTURES.computeIfAbsent(type, key -> GLOWING.contains(name(key)) ? Optional.empty() : read(key));
    }

    private static String name(RenderType type) {
        String text = type.toString();
        int open = text.indexOf('[');
        int colon = text.indexOf(':', open + 1);
        return open >= 0 && colon > open ? text.substring(open + 1, colon) : text;
    }

    @SuppressWarnings("unchecked")
    private static Optional<ResourceLocation> read(RenderType type) {
        if (blind) {
            return Optional.empty();
        }
        try {
            if (state == null) {
                Class<?> composite = Class.forName(RenderType.class.getName() + "$CompositeRenderType");
                Field found = composite.getDeclaredField("state");
                found.setAccessible(true);
                textureState = RenderType.CompositeState.class.getDeclaredField("textureState");
                textureState.setAccessible(true);
                cutoutTexture = RenderStateShard.EmptyTextureStateShard.class.getDeclaredMethod("cutoutTexture");
                cutoutTexture.setAccessible(true);
                state = found;
            }
            if (!state.getDeclaringClass().isInstance(type)) {
                return Optional.empty();
            }
            Object shard = textureState.get(state.get(type));
            return (Optional<ResourceLocation>) cutoutTexture.invoke(shard);
        } catch (ReflectiveOperationException | RuntimeException e) {
            blind = true;
            LOGGER.warn("Ruminate cannot read render type textures, so entity ghosts will not be see-through", e);
            return Optional.empty();
        }
    }

    private static final class Nowhere implements VertexConsumer {

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
