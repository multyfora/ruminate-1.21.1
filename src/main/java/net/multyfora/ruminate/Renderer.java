package net.multyfora.ruminate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.SequencedMap;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;

final class Renderer {

    private static final double FADE_BAND = 8.0D;
    private static final int PANEL_COLOR = 0x100010;
    private static final int DETAIL_COLOR = 0xAAAAAA;
    private static final int CHEVRONS = 3;
    private static final float LABEL_SCALE = 0.0145F;
    private static final float TEXT_ALPHA_FLOOR = 0.11F;
    private static final double LINE_WIDTH = 0.026D;
    private static final double PATH_WIDTH = 0.034D;
    private static final double HALO_WIDTH = 0.085D;
    private static final float HALO_STRENGTH = 0.45F;
    private static final double SWEEP_SPEED = 2.2D;
    private static final double SWEEP_REST = 3.0D;
    private static final double DASH_SPACING = 0.9D;
    private static final double DASH_LENGTH = 0.32D;
    private static final double DASH_SPEED = 1.6D;
    private static final float BEHIND_ALPHA = 0.3F;
    private static final float ITEM_SPIN = 1.2F;
    private static final float FLUID_HEIGHT = 0.875F;
    private static final int ICON_GAP = 3;
    private static final Direction[] SIDES = { Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST, null };

    private static final RenderType GHOST = RenderType.translucent();
    private static final MultiBufferSource.BufferSource WORLD_BUFFER = worldBuffer();
    private static final MultiBufferSource.BufferSource LABEL_BUFFER =
            MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
    private static final GhostBuffers ENTITY_BUFFER = new GhostBuffers();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TintedConsumer TINT = new TintedConsumer();
    private static boolean entities;
    private static boolean failedEntity;
    private static final RandomSource RANDOM = RandomSource.create();

    private record Label(Hint hint, Vec3 anchor, float alpha, double distance) {
    }

    private Renderer() {
    }

    private static MultiBufferSource.BufferSource worldBuffer() {
        SequencedMap<RenderType, ByteBufferBuilder> fixed = new LinkedHashMap<>();
        fixed.put(GHOST, new ByteBufferBuilder(GHOST.bufferSize()));
        fixed.put(RenderTypes.LINE, new ByteBufferBuilder(RenderTypes.LINE.bufferSize()));
        fixed.put(RenderTypes.GLOW, new ByteBufferBuilder(RenderTypes.GLOW.bufferSize()));
        fixed.put(RenderTypes.LINE_BEHIND, new ByteBufferBuilder(RenderTypes.LINE_BEHIND.bufferSize()));
        fixed.put(RenderTypes.GLOW_BEHIND, new ByteBufferBuilder(RenderTypes.GLOW_BEHIND.bufferSize()));
        return MultiBufferSource.immediateWithBuffers(fixed, new ByteBufferBuilder(256));
    }

    static void render(RenderLevelStageEvent event) {
        if (Tracker.SLOTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        float partialTicks = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        Vec3 look = new Vec3(camera.getLookVector());
        PoseStack ms = event.getPoseStack();
        Frustum frustum = event.getFrustum();
        float seconds = (Tracker.renderTicks + (mc.isPaused() ? 0.0F : partialTicks)) / 20.0F;
        float breath = breath();
        boolean models = RuminateConfig.mode() != RuminateConfig.Mode.MINIMAL;
        float ghostOpacity = RuminateConfig.ghostOpacity();
        boolean behind = RuminateConfig.throughWalls();
        Matrix4f pose = ms.last().pose();
        Lines out = new Lines(WORLD_BUFFER.getBuffer(RenderTypes.LINE), WORLD_BUFFER.getBuffer(RenderTypes.GLOW),
                behind ? WORLD_BUFFER.getBuffer(RenderTypes.LINE_BEHIND) : null,
                behind ? WORLD_BUFFER.getBuffer(RenderTypes.GLOW_BEHIND) : null, pose,
                RuminateConfig.outlineOpacity());

        List<Label> labels = new ArrayList<>();
        for (Slot slot : Tracker.SLOTS.values()) {
            Hint hint = slot.hint;
            if (frustum != null && !frustum.isVisible(hint.renderBounds())) {
                continue;
            }
            double range = slot.source.range();
            float reach = 1.0F - smoothstep(range - FADE_BAND, range, hint.distanceTo(cam));
            if (reach <= 0.0F) {
                continue;
            }
            if (slot.finishing()) {
                float progress = Mth.clamp(Mth.lerp(partialTicks, slot.prevDone, slot.done), 0.0F, 1.0F);
                renderCompletion(ms, level, out, cam, hint, slot.puppet, progress, reach,
                        models ? ghostOpacity : 0.0F, seconds, partialTicks);
                continue;
            }
            float fade = smoothstep(0.0F, 1.0F, Mth.lerp(partialTicks, slot.prevFade, slot.fade)) * reach;
            if (fade <= 0.01F) {
                continue;
            }
            int color = hint.wrong() ? hint.edgeColor() : hint.color();
            if (models && hint.showsModel()) {
                renderModels(ms, level, cam, hint, slot.puppet, mix(0xFFFFFF, color, 0.55F),
                        fade * (0.42F + 0.3F * breath) * ghostOpacity, 1.0F, seconds, partialTicks);
            }
            float edgeAlpha = fade * (hint.alerting() ? 0.55F + 0.35F * breath : 0.28F + 0.22F * breath);
            renderFrame(out, cam, hint, 0.0D, hint.edgeColor(), edgeAlpha, fade, seconds);
            if (hint.arrows() != null) {
                renderChevrons(out, cam, hint, fade, seconds);
            }
            if (!hint.blocked()) {
                int pointerColor = mix(hint.edgeColor(), 0xFFFFFF, 0.25F);
                for (Hint.Pointer pointer : hint.pointers()) {
                    renderPointer(out, cam, pointer, pointerColor, fade * 0.9F, seconds, true);
                }
            }
            if (!hint.path().isEmpty()) {
                renderPath(out, cam, hint, fade, seconds);
            }
            if (hint.iconAt() != null) {
                renderFloatingIcon(ms, level, camera, cam, hint, fade, seconds);
            }
            if (!models || !hint.labelled()) {
                continue;
            }
            Vec3 anchor = hint.labelAnchor();
            float labelAlpha = labelAlpha(anchor, cam, look, slot.source.labelRange()) * fade
                    * Mth.lerp(partialTicks, slot.prevSight, slot.sight);
            if (labelAlpha > 0.02F) {
                labels.add(new Label(hint, anchor, labelAlpha, anchor.distanceTo(cam)));
            }
        }
        if (entities) {
            OverlayTexture overlay = mc.gameRenderer.overlayTexture();
            overlay.setupOverlayColor();
            ENTITY_BUFFER.flush();
            overlay.teardownOverlayColor();
            entities = false;
        }
        WORLD_BUFFER.endBatch(GHOST);
        WORLD_BUFFER.endBatch(RenderTypes.LINE_BEHIND);
        WORLD_BUFFER.endBatch(RenderTypes.GLOW_BEHIND);
        WORLD_BUFFER.endBatch(RenderTypes.LINE);
        WORLD_BUFFER.endBatch(RenderTypes.GLOW);
        WORLD_BUFFER.endBatch();
        if (!labels.isEmpty() && !mc.options.hideGui) {
            labels.sort(Comparator.comparingDouble(Label::distance));
            int keep = Math.min(labels.size(), RuminateConfig.maxLabels());
            List<Label> shown = new ArrayList<>(labels.subList(0, keep));
            shown.sort((a, b) -> Double.compare(b.distance(), a.distance()));
            renderLabels(ms, level, camera, cam, shown);
        }
    }

    private record Lines(VertexConsumer lines, VertexConsumer glow, @Nullable VertexConsumer linesBehind,
            @Nullable VertexConsumer glowBehind, Matrix4f pose, float opacity) {

        void line(Vec3 at, int r, int g, int b, int a) {
            line((float) at.x, (float) at.y, (float) at.z, r, g, b, a);
        }

        void glow(Vec3 at, int r, int g, int b, int a) {
            int alpha = scale(a, opacity);
            glow.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(r, g, b, alpha);
            if (glowBehind != null) {
                glowBehind.addVertex(pose, (float) at.x, (float) at.y, (float) at.z)
                        .setColor(r, g, b, scale(alpha, BEHIND_ALPHA));
            }
        }

        void line(float x, float y, float z, int r, int g, int b, int a) {
            int alpha = scale(a, opacity);
            lines.addVertex(pose, x, y, z).setColor(r, g, b, alpha);
            if (linesBehind != null) {
                linesBehind.addVertex(pose, x, y, z).setColor(r, g, b, scale(alpha, BEHIND_ALPHA));
            }
        }

        private static int scale(int alpha, float by) {
            return Mth.clamp((int) (alpha * by), 0, 255);
        }
    }

    private static void renderModels(PoseStack ms, ClientLevel level, Vec3 cam, Hint hint, @Nullable Puppet puppet,
            int tint, float alpha, float scale, float seconds, float partialTicks) {
        if (puppet != null && puppet.entity() != null && hint.entity() != null) {
            renderEntity(ms, cam, hint, puppet.entity(), mix(0xFFFFFF, tint, 0.8F), alpha, scale, partialTicks);
        }
        if (hint.ghost() != null || !hint.parts().isEmpty()) {
            renderModel(ms, level, cam, hint, tint, alpha, scale, seconds);
        }
        if (hint.fluid() != null) {
            renderFluid(ms, level, cam, hint, tint, alpha, scale);
        }
        if (!hint.item().isEmpty()) {
            renderItemGhost(ms, level, cam, hint, mix(0xFFFFFF, tint, 0.6F), Math.min(1.0F, alpha * 1.4F), scale,
                    seconds);
        }
    }

    private static void renderEntity(PoseStack ms, Vec3 cam, Hint hint, Entity entity, int tint, float alpha,
            float scale, float partialTicks) {
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        Vec3 feet = hint.entityAt();
        float size = hint.entity().scale() * scale;
        PoseStack.Pose base = ms.last();
        ms.pushPose();
        ms.translate(feet.x - cam.x, feet.y - cam.y, feet.z - cam.z);
        ms.scale(size, size, size);
        dispatcher.setRenderShadow(false);
        try {
            float yaw = entity.getViewYRot(partialTicks);
            dispatcher.render(entity, 0.0D, 0.0D, 0.0D, yaw, partialTicks, ms, ENTITY_BUFFER.depth(),
                    LightTexture.FULL_BRIGHT);
            dispatcher.render(entity, 0.0D, 0.0D, 0.0D, yaw, partialTicks, ms, ENTITY_BUFFER.color(tint, alpha),
                    LightTexture.FULL_BRIGHT);
            entities = true;
        } catch (RuntimeException e) {
            if (!failedEntity) {
                failedEntity = true;
                LOGGER.warn("Ruminate could not draw the ghost of {}", entity.getType(), e);
            }
        } finally {
            dispatcher.setRenderShadow(true);
            while (ms.last() != base) {
                ms.popPose();
            }
        }
    }

    private static void renderModel(PoseStack ms, ClientLevel level, Vec3 cam, Hint hint, int tint, float alpha,
            float scale, float seconds) {
        VertexConsumer consumer = TINT.prepare(WORLD_BUFFER.getBuffer(GHOST), tint, alpha);
        BlockPos pos = hint.pos();
        BlockState ghost = hint.ghost();
        BlockState state = ghost != null ? ghost : Blocks.AIR.defaultBlockState();
        ms.pushPose();
        ms.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
        ms.translate(0.5D, 0.5D, 0.5D);
        if (hint.spin() != 0.0F) {
            ms.mulPose(spin(hint.spinAxis(), (seconds * hint.spin()) % Mth.TWO_PI));
        }
        ms.scale(scale, scale, scale);
        ms.translate(-0.5D, -0.5D, -0.5D);
        if (ghost != null) {
            bufferModel(ms, level, consumer, state, Minecraft.getInstance().getBlockRenderer().getBlockModel(ghost));
        }
        for (Hint.Part part : hint.parts()) {
            ms.pushPose();
            ms.translate(0.5D, 0.5D, 0.5D);
            ms.mulPose(new Quaternionf(part.rotation()));
            ms.translate(-0.5D, -0.5D, -0.5D);
            BakedModel model = part.model().get();
            if (model != null) {
                bufferModel(ms, level, consumer, state, model);
            }
            ms.popPose();
        }
        ms.popPose();
    }

    private static Quaternionf spin(Direction.Axis axis, float angle) {
        return switch (axis) {
            case X -> Axis.XP.rotation(angle);
            case Y -> Axis.YP.rotation(angle);
            case Z -> Axis.ZP.rotation(angle);
        };
    }

    private static void bufferModel(PoseStack ms, ClientLevel level, VertexConsumer consumer, BlockState state,
            BakedModel model) {
        PoseStack.Pose pose = ms.last();
        for (Direction side : SIDES) {
            RANDOM.setSeed(42L);
            for (BakedQuad quad : model.getQuads(state, side, RANDOM, ModelData.EMPTY, null)) {
                float shade = level.getShade(quad.getDirection(), quad.isShade());
                consumer.putBulkData(pose, quad, shade, shade, shade, 1.0F, LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY);
            }
        }
    }

    private static void renderFluid(PoseStack ms, ClientLevel level, Vec3 cam, Hint hint, int tint, float alpha,
            float scale) {
        Fluid fluid = hint.fluid();
        FluidState state = fluid.defaultFluidState();
        BlockPos pos = hint.pos();
        IClientFluidTypeExtensions fluidType = IClientFluidTypeExtensions.of(fluid);
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(fluidType.getStillTexture(state, level, pos));
        int fluidColor = fluidType.getTintColor(state, level, pos);
        VertexConsumer consumer = TINT.prepare(WORLD_BUFFER.getBuffer(GHOST), tint, alpha);
        ms.pushPose();
        ms.translate(pos.getX() - cam.x + 0.5D, pos.getY() - cam.y + 0.5D, pos.getZ() - cam.z + 0.5D);
        ms.scale(scale, scale, scale);
        ms.translate(-0.5D, -0.5D, -0.5D);
        PoseStack.Pose pose = ms.last();
        float e = 0.002F;
        float[] lo = { e, e, e };
        float[] hi = { 1.0F - e, FLUID_HEIGHT, 1.0F - e };
        for (Direction side : Direction.values()) {
            float shade = level.getShade(side, true);
            int r = (int) (((fluidColor >> 16) & 0xFF) * shade);
            int g = (int) (((fluidColor >> 8) & 0xFF) * shade);
            int b = (int) ((fluidColor & 0xFF) * shade);
            float[][] corners = face(side, lo, hi);
            for (float[] corner : corners) {
                float u = side.getAxis() == Direction.Axis.X ? corner[2] : corner[0];
                float v = side.getAxis() == Direction.Axis.Y ? corner[2] : 1.0F - corner[1];
                consumer.addVertex(pose.pose(), corner[0], corner[1], corner[2])
                        .setColor(r, g, b, 255)
                        .setUv(sprite.getU(u), sprite.getV(v))
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(pose, side.getStepX(), side.getStepY(), side.getStepZ());
            }
        }
        ms.popPose();
    }

    private static float[][] face(Direction side, float[] lo, float[] hi) {
        float x0 = lo[0];
        float y0 = lo[1];
        float z0 = lo[2];
        float x1 = hi[0];
        float y1 = hi[1];
        float z1 = hi[2];
        return switch (side) {
            case DOWN -> new float[][] { { x0, y0, z0 }, { x1, y0, z0 }, { x1, y0, z1 }, { x0, y0, z1 } };
            case UP -> new float[][] { { x0, y1, z0 }, { x0, y1, z1 }, { x1, y1, z1 }, { x1, y1, z0 } };
            case NORTH -> new float[][] { { x0, y0, z0 }, { x0, y1, z0 }, { x1, y1, z0 }, { x1, y0, z0 } };
            case SOUTH -> new float[][] { { x0, y0, z1 }, { x1, y0, z1 }, { x1, y1, z1 }, { x0, y1, z1 } };
            case WEST -> new float[][] { { x0, y0, z0 }, { x0, y0, z1 }, { x0, y1, z1 }, { x0, y1, z0 } };
            case EAST -> new float[][] { { x1, y0, z0 }, { x1, y1, z0 }, { x1, y1, z1 }, { x1, y0, z1 } };
        };
    }

    private static void renderItemGhost(PoseStack ms, ClientLevel level, Vec3 cam, Hint hint, int tint, float alpha,
            float scale, float seconds) {
        ItemStack stack = hint.item();
        BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(stack, level, null, 0);
        Vec3 at = hint.itemAt();
        float size = (model.isGui3d() ? 1.1F : 0.7F) * hint.itemScale() * scale;
        float turn = hint.spin() != 0.0F ? hint.spin() : ITEM_SPIN;
        ms.pushPose();
        ms.translate(at.x - cam.x, at.y - cam.y + Math.sin(seconds * 2.2F) * 0.06D, at.z - cam.z);
        ms.mulPose(spin(hint.spin() != 0.0F ? hint.spinAxis() : Direction.Axis.Y, (seconds * turn) % Mth.TWO_PI));
        ms.scale(size, size, size);
        bufferItem(ms, level, WORLD_BUFFER, TINT.prepare(WORLD_BUFFER.getBuffer(GHOST), tint, alpha), stack, model,
                ItemDisplayContext.FIXED);
        ms.popPose();
    }

    private static void bufferItem(PoseStack ms, ClientLevel level, MultiBufferSource buffers,
            VertexConsumer consumer, ItemStack stack, BakedModel model, ItemDisplayContext context) {
        Minecraft mc = Minecraft.getInstance();
        ms.pushPose();
        BakedModel shown = ClientHooks.handleCameraTransforms(ms, model, context, false);
        ms.translate(-0.5F, -0.5F, -0.5F);
        if (shown.isCustomRenderer()) {
            IClientItemExtensions.of(stack).getCustomRenderer().renderByItem(stack, context, ms, buffers,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            ms.popPose();
            return;
        }
        boolean flat = !shown.usesBlockLight();
        PoseStack.Pose pose = ms.last();
        for (BakedModel pass : shown.getRenderPasses(stack, true)) {
            for (Direction side : SIDES) {
                RANDOM.setSeed(42L);
                for (BakedQuad quad : pass.getQuads(null, side, RANDOM)) {
                    int color = quad.isTinted() ? mc.getItemColors().getColor(stack, quad.getTintIndex()) : -1;
                    float shade = flat ? 1.0F : level.getShade(quad.getDirection(), quad.isShade());
                    consumer.putBulkData(pose, quad, ((color >> 16) & 0xFF) / 255.0F * shade,
                            ((color >> 8) & 0xFF) / 255.0F * shade, (color & 0xFF) / 255.0F * shade, 1.0F,
                            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, true);
                }
            }
        }
        ms.popPose();
    }

    private static void renderFloatingIcon(PoseStack ms, ClientLevel level, Camera camera, Vec3 cam, Hint hint,
            float fade, float seconds) {
        Vec3 at = hint.iconAt();
        float size = (float) hint.iconSize();
        ms.pushPose();
        ms.translate(at.x - cam.x, at.y - cam.y + Math.sin(seconds * 2.0F) * 0.05D, at.z - cam.z);
        ms.mulPose(camera.rotation());
        ms.scale(size, -size, size);
        drawIcon(ms, level, WORLD_BUFFER, hint.icon(), -0.5F, -0.5F, 1.0F, Math.min(1.0F, fade * 1.1F), false);
        ms.popPose();
    }

    private static void drawIcon(PoseStack ms, ClientLevel level, MultiBufferSource buffers, Icon icon, float x,
            float y, float size, float alpha, boolean onTop) {
        if (icon.kind() == Icon.Kind.ITEM) {
            ItemStack stack = icon.item();
            BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(stack, level, null, 0);
            VertexConsumer consumer = TINT.prepare(buffers.getBuffer(onTop ? RenderTypes.GHOST_ON_TOP : GHOST),
                    icon.tintColor(), alpha);
            ms.pushPose();
            ms.translate(x + size / 2.0F, y + size / 2.0F, 0.0F);
            ms.scale(size, -size, size);
            bufferItem(ms, level, buffers, consumer, stack, model, ItemDisplayContext.GUI);
            ms.popPose();
            return;
        }
        Icon.Region region = icon.resolve();
        float width = region.aspect() >= 1.0F ? size : size * region.aspect();
        float height = region.aspect() >= 1.0F ? size / region.aspect() : size;
        float x0 = x + (size - width) / 2.0F;
        float y0 = y + (size - height) / 2.0F;
        float x1 = x0 + width;
        float y1 = y0 + height;
        int color = argb(icon.tintColor(), alpha);
        Matrix4f pose = ms.last().pose();
        VertexConsumer consumer = buffers.getBuffer(RenderTypes.icon(region.texture(), onTop));
        consumer.addVertex(pose, x0, y0, 0.0F).setUv(region.u0(), region.v0()).setColor(color);
        consumer.addVertex(pose, x0, y1, 0.0F).setUv(region.u0(), region.v1()).setColor(color);
        consumer.addVertex(pose, x1, y1, 0.0F).setUv(region.u1(), region.v1()).setColor(color);
        consumer.addVertex(pose, x1, y0, 0.0F).setUv(region.u1(), region.v0()).setColor(color);
    }

    private static void renderFrame(Lines out, Vec3 cam, Hint hint, double grow, int color, float alpha, float fade,
            float seconds) {
        if (alpha <= 0.01F) {
            return;
        }
        Frame frame = hint.frame();
        Vec3 centre = hint.centre();
        AABB box = hint.box();
        double half = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) / 2.0D;
        double scale = 1.0D + grow / Math.max(0.5D, half);
        List<Vec3> segments = frame.lines();
        for (int i = 0; i + 1 < segments.size(); i += 2) {
            Vec3 a = centre.add(segments.get(i).subtract(centre).scale(scale)).subtract(cam);
            Vec3 b = centre.add(segments.get(i + 1).subtract(centre).scale(scale)).subtract(cam);
            ribbon(out, a, b, color, alpha, LINE_WIDTH);
        }
        for (AABB fill : frame.fills()) {
            fill(out, fill.move(-cam.x, -cam.y, -cam.z), color, alpha * 0.14F);
        }
        List<List<Vec3>> sweep = frame.sweep();
        if (!sweep.isEmpty() && grow == 0.0D) {
            double length = sweep.size();
            double travel = (seconds * SWEEP_SPEED) % (length + SWEEP_REST);
            if (travel < length) {
                int index = Mth.floor(travel);
                Vec3 offset = frame.sweepStep().scale(travel - index).subtract(cam);
                float pulse = (float) Math.sin(Math.PI * travel / length) * fade * 0.75F;
                int bright = mix(color, 0xFFFFFF, 0.35F);
                List<Vec3> ring = sweep.get(index);
                for (int i = 0; i < ring.size(); i++) {
                    ribbon(out, ring.get(i).add(offset), ring.get((i + 1) % ring.size()).add(offset), bright, pulse,
                            LINE_WIDTH);
                }
            }
        }
    }

    private static void ribbon(Lines out, Vec3 a, Vec3 b, int color, float alpha, double width) {
        Vec3 along = b.subtract(a);
        double length = along.length();
        if (length < 1.0E-4D) {
            return;
        }
        Vec3 dir = along.scale(1.0D / length);
        Vec3 mid = a.add(b).scale(0.5D);
        Vec3 sideways = dir.cross(mid);
        double reach = sideways.length();
        if (reach < 1.0E-6D) {
            return;
        }
        double widen = Math.max(1.0D, mid.length() / 14.0D);
        Vec3 side = sideways.scale(1.0D / reach);
        Vec3 core = side.scale(width * widen / 2.0D);
        Vec3 cap = dir.scale(width * widen / 2.0D);
        Vec3 from = a.subtract(cap);
        Vec3 to = b.add(cap);
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int bl = color & 0xFF;
        int coreAlpha = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        out.line(from.add(core), r, g, bl, coreAlpha);
        out.line(from.subtract(core), r, g, bl, coreAlpha);
        out.line(to.subtract(core), r, g, bl, coreAlpha);
        out.line(to.add(core), r, g, bl, coreAlpha);
        Vec3 halo = side.scale(HALO_WIDTH * widen);
        int haloAlpha = Mth.clamp((int) (alpha * HALO_STRENGTH * 255.0F), 0, 255);
        out.glow(from, r, g, bl, haloAlpha);
        out.glow(to, r, g, bl, haloAlpha);
        out.glow(to.add(halo), r, g, bl, 0);
        out.glow(from.add(halo), r, g, bl, 0);
        out.glow(from, r, g, bl, haloAlpha);
        out.glow(to, r, g, bl, haloAlpha);
        out.glow(to.subtract(halo), r, g, bl, 0);
        out.glow(from.subtract(halo), r, g, bl, 0);
    }

    private static void fill(Lines out, AABB box, int color, float alpha) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        float[] lo = { (float) box.minX, (float) box.minY, (float) box.minZ };
        float[] hi = { (float) box.maxX, (float) box.maxY, (float) box.maxZ };
        for (Direction side : Direction.values()) {
            for (float[] corner : face(side, lo, hi)) {
                out.line(corner[0], corner[1], corner[2], r, g, b, a);
            }
        }
    }

    private static void renderCompletion(PoseStack ms, ClientLevel level, Lines out, Vec3 cam, Hint hint,
            @Nullable Puppet puppet, float progress, float reach, float ghostOpacity, float seconds,
            float partialTicks) {
        float ease = 1.0F - (1.0F - progress) * (1.0F - progress);
        float alpha = (float) Math.pow(1.0F - progress, 1.4F) * reach;
        if (alpha <= 0.01F) {
            return;
        }
        int done = RuminateConfig.doneColor();
        if (ghostOpacity > 0.0F && hint.showsModel()) {
            renderModels(ms, level, cam, hint, puppet, mix(0xFFFFFF, done, 0.7F), alpha * 0.6F * ghostOpacity,
                    1.0F + 0.1F * ease, seconds, partialTicks);
        }
        renderFrame(out, cam, hint, 0.03D + 0.14D * ease, done, alpha * 0.9F, alpha, seconds);
    }

    private static void renderChevrons(Lines out, Vec3 cam, Hint hint, float fade, float seconds) {
        Vec3 flow = Vec3.atLowerCornerOf(hint.arrows().getNormal());
        Vec3 centre = hint.centre();
        Vec3 toCam = cam.subtract(centre);
        Vec3 across = toCam.subtract(flow.scale(toCam.dot(flow)));
        double reach = across.length();
        if (reach < 1.0E-3D) {
            return;
        }
        Vec3 normal = across.scale(1.0D / reach);
        float sideways = (float) Mth.clamp(reach / toCam.length() * 1.8D, 0.0D, 1.0D);
        Vec3 side = flow.cross(normal);
        AABB box = hint.box();
        double half = (Math.abs(normal.x) * box.getXsize() + Math.abs(normal.y) * box.getYsize()
                + Math.abs(normal.z) * box.getZsize()) / 2.0D;
        boolean wide = half > 0.6D;
        double size = wide ? 1.5D : 1.0D;
        Vec3 lift = normal.scale(wide ? half + 0.25D : 0.3D);
        int color = mix(hint.color(), 0xFFFFFF, 0.3F);
        for (int i = 0; i < CHEVRONS; i++) {
            double phase = ((seconds * 0.55D + i / (double) CHEVRONS) % 1.0D + 1.0D) % 1.0D;
            float alpha = (float) Math.pow(Math.sin(Math.PI * phase), 1.5D) * fade * sideways * 0.85F;
            if (alpha <= 0.01F) {
                continue;
            }
            Vec3 tip = centre.add(lift).add(flow.scale((phase - 0.5D) * size + 0.06D)).subtract(cam);
            Vec3 back = tip.subtract(flow.scale(0.12D * size));
            strip(out, tip, back.add(side.scale(0.11D * size)), normal, color, alpha);
            strip(out, tip, back.subtract(side.scale(0.11D * size)), normal, color, alpha);
        }
    }

    private static void strip(Lines out, Vec3 from, Vec3 to, Vec3 normal, int color, float alpha) {
        Vec3 along = to.subtract(from).normalize();
        Vec3 width = along.cross(normal).normalize().scale(0.018D);
        Vec3 start = from.subtract(along.scale(0.012D));
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        out.glow(start.add(width), r, g, b, a);
        out.glow(start.subtract(width), r, g, b, a);
        out.glow(to.subtract(width), r, g, b, a);
        out.glow(to.add(width), r, g, b, a);
    }

    private static void renderPointer(Lines out, Vec3 cam, Hint.Pointer pointer, int color, float alpha,
            float seconds, boolean bob) {
        Vec3 dir = pointer.direction();
        double length = pointer.length();
        double push = bob ? (Math.sin(seconds * 4.2D) - 1.0D) * 0.05D : 0.0D;
        Vec3 tip = pointer.tip().add(dir.scale(push)).subtract(cam);
        Vec3 toCam = tip.subtract(dir.scale(length / 2.0D)).reverse();
        double distance = toCam.length();
        Vec3 across = toCam.subtract(dir.scale(toCam.dot(dir)));
        double reach = across.length();
        if (reach < 1.0E-4D || distance < 1.0E-4D) {
            return;
        }
        float facing = (float) Mth.clamp(reach / distance * 2.5D, 0.0D, 1.0D);
        float a = alpha * facing;
        if (a <= 0.01F) {
            return;
        }
        Vec3 normal = across.scale(1.0D / reach);
        Vec3 side = dir.cross(normal).normalize();
        double head = Math.min(0.3D, length * 0.45D);
        double headHalf = head * 0.62D;
        double shaftHalf = Math.max(0.03D, head * 0.17D);
        Vec3 neck = tip.subtract(dir.scale(head));
        Vec3 notch = neck.add(dir.scale(head * 0.22D));
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int full = Mth.clamp((int) (a * 255.0F), 0, 255);
        int faint = Mth.clamp((int) (a * 0.3F * 255.0F), 0, 255);
        int halo = Mth.clamp((int) (a * 0.35F * 255.0F), 0, 255);
        if (length > head + 1.0E-3D) {
            Vec3 tail = tip.subtract(dir.scale(length));
            out.line(tail.add(side.scale(shaftHalf)), r, g, b, faint);
            out.line(tail.subtract(side.scale(shaftHalf)), r, g, b, faint);
            out.line(notch.subtract(side.scale(shaftHalf)), r, g, b, full);
            out.line(notch.add(side.scale(shaftHalf)), r, g, b, full);
            double glowHalf = shaftHalf * 2.6D;
            out.glow(tail.add(side.scale(glowHalf)), r, g, b, 0);
            out.glow(tail.subtract(side.scale(glowHalf)), r, g, b, 0);
            out.glow(notch.subtract(side.scale(glowHalf)), r, g, b, halo);
            out.glow(notch.add(side.scale(glowHalf)), r, g, b, halo);
        }
        Vec3 left = neck.add(side.scale(headHalf));
        Vec3 right = neck.subtract(side.scale(headHalf));
        out.line(tip, r, g, b, full);
        out.line(left, r, g, b, full);
        out.line(notch, r, g, b, full);
        out.line(right, r, g, b, full);
        double grow = 0.06D;
        Vec3 glowTip = tip.add(dir.scale(grow));
        Vec3 glowNeck = neck.subtract(dir.scale(grow * 0.5D));
        out.glow(glowTip, r, g, b, halo);
        out.glow(glowNeck.add(side.scale(headHalf + grow)), r, g, b, halo);
        out.glow(notch, r, g, b, halo);
        out.glow(glowNeck.subtract(side.scale(headHalf + grow)), r, g, b, halo);
    }

    private static void renderPath(Lines out, Vec3 cam, Hint hint, float fade, float seconds) {
        List<Vec3> points = hint.path();
        int count = points.size();
        int color = hint.edgeColor();
        double[] at = new double[count];
        for (int i = 0; i + 1 < count; i++) {
            at[i + 1] = at[i] + points.get(i).distanceTo(points.get(i + 1));
            ribbon(out, points.get(i).subtract(cam), points.get(i + 1).subtract(cam), color, fade * 0.32F,
                    PATH_WIDTH);
        }
        double total = at[count - 1];
        if (total < 1.0E-3D) {
            return;
        }
        int bright = mix(color, 0xFFFFFF, 0.4F);
        double offset = (seconds * DASH_SPEED) % DASH_SPACING;
        for (double s = offset - DASH_SPACING; s < total; s += DASH_SPACING) {
            double s0 = Math.max(0.0D, s);
            double s1 = Math.min(total, s + DASH_LENGTH);
            if (s1 - s0 < 1.0E-3D) {
                continue;
            }
            float edge = (float) Mth.clamp(Math.min(s0, total - s1) / 0.4D, 0.0D, 1.0D);
            float alpha = fade * 0.7F * (0.3F + 0.7F * edge);
            for (int i = 0; i + 1 < count; i++) {
                if (at[i + 1] <= s0 || at[i] >= s1 || at[i + 1] - at[i] < 1.0E-6D) {
                    continue;
                }
                Vec3 a = points.get(i);
                Vec3 b = points.get(i + 1);
                double span = at[i + 1] - at[i];
                Vec3 from = a.lerp(b, (Math.max(s0, at[i]) - at[i]) / span);
                Vec3 to = a.lerp(b, (Math.min(s1, at[i + 1]) - at[i]) / span);
                ribbon(out, from.subtract(cam), to.subtract(cam), bright, alpha, PATH_WIDTH * 1.25D);
            }
        }
        Vec3 end = points.get(count - 1);
        for (int i = count - 2; i >= 0; i--) {
            Vec3 before = points.get(i);
            if (before.distanceToSqr(end) > 1.0E-6D) {
                double head = Math.min(0.28D, before.distanceTo(end));
                Vec3 tip = end.add(end.subtract(before).normalize().scale(head * 0.5D));
                renderPointer(out, cam, new Hint.Pointer(tip, end.subtract(before), head), bright, fade * 0.85F,
                        seconds, false);
                break;
            }
        }
    }

    private static float labelAlpha(Vec3 anchor, Vec3 cam, Vec3 look, double labelRange) {
        Vec3 toward = anchor.subtract(cam);
        double distance = toward.length();
        if (distance < 1.0E-3D) {
            return 0.0F;
        }
        float near = 1.0F - smoothstep(labelRange - 3.0D, labelRange, distance);
        double cosine = toward.scale(1.0D / distance).dot(look);
        double widen = 0.12D * (1.0D - Math.min(distance, 6.0D) / 6.0D);
        float aim = smoothstep(0.86D - widen, 0.95D - widen, cosine);
        return near * aim;
    }

    private static void renderLabels(PoseStack ms, ClientLevel level, Camera camera, Vec3 cam, List<Label> labels) {
        Font font = Minecraft.getInstance().font;
        MultiBufferSource.BufferSource source = LABEL_BUFFER;
        float sizing = LABEL_SCALE * RuminateConfig.labelScale();
        for (Label label : labels) {
            Hint hint = label.hint();
            float alpha = label.alpha();
            List<Component> lines = hint.label();
            int textWidth = 0;
            for (Component line : lines) {
                textWidth = Math.max(textWidth, font.width(line));
            }
            int count = lines.size();
            int textHeight = font.lineHeight * count + Math.max(0, count - 2);
            boolean withIcon = hint.iconInLabel();
            int iconSize = withIcon ? (count == 1 ? font.lineHeight : 16) : 0;
            int indent = withIcon ? iconSize + ICON_GAP : 0;
            int width = textWidth + indent;
            int height = Math.max(textHeight, iconSize);
            boolean beside = hint.labelBeside();

            ms.pushPose();
            Vec3 anchor = label.anchor();
            ms.translate(anchor.x - cam.x, anchor.y - cam.y, anchor.z - cam.z);
            ms.mulPose(camera.rotation());
            float scale = sizing * (float) Mth.clamp(label.distance() / 5.0D, 1.0D, 2.2D);
            ms.scale(scale, -scale, scale);
            Matrix4f pose = ms.last().pose();
            float clearance = 0.62F / scale;
            float x0 = beside ? clearance + 9.0F : -width / 2.0F;
            float y0 = beside ? -height / 2.0F : -height - 9.0F;

            int color = hint.edgeColor();
            VertexConsumer panel = source.getBuffer(RenderTypes.PANEL);
            panel(panel, pose, x0, y0, width, height, color, alpha, beside ? clearance : Float.NaN);
            source.endBatch(RenderTypes.PANEL);

            float textAlpha = TEXT_ALPHA_FLOOR + (1.0F - TEXT_ALPHA_FLOOR) * alpha;
            int titleColor = argb(mix(color, 0xFFFFFF, 0.3F), textAlpha);
            int detailColor = argb(DETAIL_COLOR, textAlpha * 0.9F + 0.01F);
            float textX = x0 + indent;
            float textY = y0 + (height - textHeight) / 2.0F;
            for (int i = 0; i < count; i++) {
                float y = i == 0 ? textY : textY + i * (font.lineHeight + 1);
                font.drawInBatch(lines.get(i), textX, y, i == 0 ? titleColor : detailColor, false, pose, source,
                        Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
            }
            source.endBatch();
            if (withIcon) {
                drawIcon(ms, level, source, hint.icon(), x0, y0 + (height - iconSize) / 2.0F, iconSize, textAlpha,
                        true);
                source.endBatch();
            }
            ms.popPose();
        }
    }

    private static void panel(VertexConsumer consumer, Matrix4f pose, float x0, float y0, int width, int height,
            int color, float alpha, float stemFrom) {
        float x1 = x0 + width;
        float y1 = y0 + height;
        int background = argb(PANEL_COLOR, alpha * 0.86F);
        rect(consumer, pose, x0 - 3, y0 - 4, x1 + 3, y0 - 3, background, background);
        rect(consumer, pose, x0 - 3, y1 + 2, x1 + 3, y1 + 3, background, background);
        rect(consumer, pose, x0 - 3, y0 - 3, x1 + 3, y1 + 2, background, background);
        rect(consumer, pose, x0 - 4, y0 - 3, x0 - 3, y1 + 2, background, background);
        rect(consumer, pose, x1 + 3, y0 - 3, x1 + 4, y1 + 2, background, background);
        int top = argb(color, alpha * 0.8F);
        int bottom = argb(mix(color, 0x000000, 0.45F), alpha * 0.55F);
        rect(consumer, pose, x0 - 3, y0 - 2, x0 - 2, y1 + 1, top, bottom);
        rect(consumer, pose, x1 + 2, y0 - 2, x1 + 3, y1 + 1, top, bottom);
        rect(consumer, pose, x0 - 3, y0 - 3, x1 + 3, y0 - 2, top, top);
        rect(consumer, pose, x0 - 3, y1 + 1, x1 + 3, y1 + 2, bottom, bottom);
        int stem = argb(color, alpha * 0.6F);
        int stemEnd = argb(color, 0.0F);
        if (Float.isNaN(stemFrom)) {
            rect(consumer, pose, -0.5F, y1 + 3, 0.5F, y1 + 9, stem, stemEnd);
        } else {
            float mid = (y0 + y1) / 2.0F;
            consumer.addVertex(pose, stemFrom, mid - 0.5F, 0.0F).setColor(stemEnd);
            consumer.addVertex(pose, stemFrom, mid + 0.5F, 0.0F).setColor(stemEnd);
            consumer.addVertex(pose, x0 - 4, mid + 0.5F, 0.0F).setColor(stem);
            consumer.addVertex(pose, x0 - 4, mid - 0.5F, 0.0F).setColor(stem);
        }
    }

    private static void rect(VertexConsumer consumer, Matrix4f pose, float x0, float y0, float x1, float y1, int top,
            int bottom) {
        consumer.addVertex(pose, x0, y0, 0.0F).setColor(top);
        consumer.addVertex(pose, x0, y1, 0.0F).setColor(bottom);
        consumer.addVertex(pose, x1, y1, 0.0F).setColor(bottom);
        consumer.addVertex(pose, x1, y0, 0.0F).setColor(top);
    }

    private static float breath() {
        double period = 2500.0D;
        double timer = System.currentTimeMillis() % period;
        double alpha = 0.55D - 0.2D * Math.cos(2.0D * Math.PI * timer / period);
        return (float) Mth.clamp((alpha - 0.35D) / 0.4D, 0.0D, 1.0D);
    }

    private static float smoothstep(double from, double to, double value) {
        double t = Mth.clamp((value - from) / (to - from), 0.0D, 1.0D);
        return (float) (t * t * (3.0D - 2.0D * t));
    }

    private static int mix(int from, int to, float t) {
        int r = (int) Mth.lerp(t, (from >> 16) & 0xFF, (to >> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (from >> 8) & 0xFF, (to >> 8) & 0xFF);
        int b = (int) Mth.lerp(t, from & 0xFF, to & 0xFF);
        return (r << 16) | (g << 8) | b;
    }

    private static int argb(int rgb, float alpha) {
        return (Mth.clamp((int) (alpha * 255.0F), 0, 255) << 24) | (rgb & 0xFFFFFF);
    }
}
