package net.multyfora.ruminate;

import com.mojang.blaze3d.vertex.VertexConsumer;

final class TintedConsumer implements VertexConsumer {

    private VertexConsumer delegate;
    private float red;
    private float green;
    private float blue;
    private float alpha;
    private float shade = 1.0F;

    TintedConsumer prepare(VertexConsumer delegate, int rgb, float alpha) {
        return prepare(delegate, rgb, alpha, false);
    }

    TintedConsumer prepare(VertexConsumer delegate, int rgb, float alpha, boolean premultiply) {
        this.delegate = delegate;
        this.alpha = Math.clamp(alpha, 0.0F, 1.0F);
        this.shade = premultiply ? this.alpha : 1.0F;
        this.red = ((rgb >> 16) & 0xFF) / 255.0F * shade;
        this.green = ((rgb >> 8) & 0xFF) / 255.0F * shade;
        this.blue = (rgb & 0xFF) / 255.0F * shade;
        return this;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        delegate.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        delegate.setColor((int) (r * red), (int) (g * green), (int) (b * blue), (int) (a * alpha));
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        delegate.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        delegate.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        delegate.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        delegate.setNormal(x, y, z);
        return this;
    }
}
