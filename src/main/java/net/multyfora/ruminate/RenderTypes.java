package net.multyfora.ruminate;

import java.util.function.Function;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.Util;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

final class RenderTypes extends RenderStateShard {

    private static final DepthTestStateShard BEHIND = new DepthTestStateShard(">", 516);
    private static final ShaderStateShard TEXTURED_SHADER = new ShaderStateShard(
            GameRenderer::getPositionTexColorShader);

    static final RenderType GLOW = color("ruminate_glow", LIGHTNING_TRANSPARENCY, LEQUAL_DEPTH_TEST, 1024);
    static final RenderType LINE = color("ruminate_line", TRANSLUCENT_TRANSPARENCY, LEQUAL_DEPTH_TEST, 4096);
    static final RenderType GLOW_BEHIND = color("ruminate_glow_behind", LIGHTNING_TRANSPARENCY, BEHIND, 1024);
    static final RenderType LINE_BEHIND = color("ruminate_line_behind", TRANSLUCENT_TRANSPARENCY, BEHIND, 4096);
    static final RenderType PANEL = color("ruminate_panel", TRANSLUCENT_TRANSPARENCY, NO_DEPTH_TEST, 1024);

    static final RenderType GHOST_ON_TOP = RenderType.create("ruminate_ghost_on_top", DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS, 1 << 16, false, true, RenderType.CompositeState.builder()
                    .setLightmapState(LIGHTMAP)
                    .setShaderState(RENDERTYPE_TRANSLUCENT_SHADER)
                    .setTextureState(BLOCK_SHEET)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .createCompositeState(false));

    private static final Function<ResourceLocation, RenderType> ENTITY_DEPTH = Util.memoize(
            texture -> RenderType.create("ruminate_entity_depth", DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS, 1536, false, false, RenderType.CompositeState.builder()
                            .setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
                            .setTextureState(new TextureStateShard(texture, false, false))
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            .setOverlayState(OVERLAY)
                            .setWriteMaskState(DEPTH_WRITE)
                            .createCompositeState(false)));
    private static final Function<ResourceLocation, RenderType> ENTITY_GHOST = Util.memoize(
            texture -> RenderType.create("ruminate_entity_ghost", DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS, 1536, false, true, RenderType.CompositeState.builder()
                            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                            .setTextureState(new TextureStateShard(texture, false, false))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            .setOverlayState(OVERLAY)
                            .setWriteMaskState(COLOR_WRITE)
                            .createCompositeState(false)));
    private static final Function<ResourceLocation, RenderType> ICON = Util.memoize(
            texture -> icon("ruminate_icon", texture, LEQUAL_DEPTH_TEST));
    private static final Function<ResourceLocation, RenderType> ICON_ON_TOP = Util.memoize(
            texture -> icon("ruminate_icon_on_top", texture, NO_DEPTH_TEST));

    private RenderTypes() {
        super("ruminate", () -> {
        }, () -> {
        });
    }

    static RenderType entityDepth(ResourceLocation texture) {
        return ENTITY_DEPTH.apply(texture);
    }

    static RenderType entityGhost(ResourceLocation texture) {
        return ENTITY_GHOST.apply(texture);
    }

    static RenderType icon(ResourceLocation texture, boolean onTop) {
        return (onTop ? ICON_ON_TOP : ICON).apply(texture);
    }

    private static RenderType color(String name, TransparencyStateShard transparency, DepthTestStateShard depth,
            int size) {
        return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, size, false,
                true, RenderType.CompositeState.builder()
                        .setShaderState(POSITION_COLOR_SHADER)
                        .setTransparencyState(transparency)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .setDepthTestState(depth)
                        .createCompositeState(false));
    }

    private static RenderType icon(String name, ResourceLocation texture, DepthTestStateShard depth) {
        return RenderType.create(name, DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 256, false,
                true, RenderType.CompositeState.builder()
                        .setShaderState(TEXTURED_SHADER)
                        .setTextureState(new TextureStateShard(texture, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .setDepthTestState(depth)
                        .createCompositeState(false));
    }
}
