package net.multyfora.ruminate;

import java.util.Objects;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

public final class Icon {

    enum Kind {
        SPRITE, TEXTURE, ITEM
    }

    record Region(ResourceLocation texture, float u0, float v0, float u1, float v1, float aspect) {
    }

    public static final Icon CHECK = sprite(vanilla("container/beacon/confirm")).region(1, 3, 15, 14);
    public static final Icon CROSS = sprite(vanilla("container/beacon/cancel")).region(1, 2, 15, 15);
    public static final Icon TICK = sprite(vanilla("icon/checkmark"));
    public static final Icon INFO = sprite(vanilla("icon/info"));
    public static final Icon WARNING = sprite(vanilla("world_list/warning")).region(4, 5, 10, 22);
    public static final Icon ARROW = sprite(vanilla("container/villager/trade_arrow"));
    public static final Icon HEART = sprite(vanilla("hud/heart/full")).region(1, 1, 7, 7);
    public static final Icon SEARCH = sprite(vanilla("icon/search"));
    public static final Icon PICKAXE = sprite(vanilla("statistics/block_mined")).region(2, 1, 15, 15);
    public static final Icon MOUSE = sprite(vanilla("toast/mouse")).region(3, 0, 14, 20);
    public static final Icon RIGHT_CLICK = sprite(vanilla("toast/right_click")).region(3, 0, 14, 20);
    public static final Icon REDSTONE = sprite(vanilla("container/crafter/powered_redstone"));
    public static final Icon REDSTONE_OFF = sprite(vanilla("container/crafter/unpowered_redstone"));

    private final Kind kind;
    private final ResourceLocation location;
    private final ItemStack item;
    private final int textureWidth;
    private final int textureHeight;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final int tint;

    private Icon(Kind kind, ResourceLocation location, ItemStack item, int textureWidth, int textureHeight, int x,
            int y, int width, int height, int tint) {
        this.kind = kind;
        this.location = location;
        this.item = item;
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.tint = tint;
    }

    public static Icon sprite(ResourceLocation sprite) {
        return new Icon(Kind.SPRITE, Objects.requireNonNull(sprite), ItemStack.EMPTY, 0, 0, 0, 0, 0, 0, 0xFFFFFF);
    }

    public static Icon texture(ResourceLocation texture) {
        return texture(texture, 1, 1);
    }

    public static Icon texture(ResourceLocation texture, int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Texture size must be positive");
        }
        return new Icon(Kind.TEXTURE, Objects.requireNonNull(texture), ItemStack.EMPTY, width, height, 0, 0, width,
                height, 0xFFFFFF);
    }

    public static Icon item(ItemStack stack) {
        return new Icon(Kind.ITEM, ResourceLocation.withDefaultNamespace("missingno"), stack.copyWithCount(1), 0, 0,
                0, 0, 0, 0, 0xFFFFFF);
    }

    public static Icon item(ItemLike item) {
        return item(new ItemStack(item));
    }

    private static ResourceLocation vanilla(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }

    public Icon region(int x, int y, int width, int height) {
        if (kind == Kind.ITEM) {
            throw new IllegalStateException("Item icons have no region");
        }
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Region size must be positive");
        }
        return new Icon(kind, location, item, textureWidth, textureHeight, x, y, width, height, tint);
    }

    public Icon tint(int rgb) {
        return new Icon(kind, location, item, textureWidth, textureHeight, x, y, width, height, rgb & 0xFFFFFF);
    }

    Kind kind() {
        return kind;
    }

    ItemStack item() {
        return item;
    }

    int tintColor() {
        return tint;
    }

    Region resolve() {
        if (kind == Kind.SPRITE) {
            TextureAtlasSprite sprite = Minecraft.getInstance().getGuiSprites().getSprite(location);
            float spriteWidth = sprite.contents().width();
            float spriteHeight = sprite.contents().height();
            if (width <= 0) {
                return new Region(sprite.atlasLocation(), sprite.getU0(), sprite.getV0(), sprite.getU1(),
                        sprite.getV1(), spriteWidth / spriteHeight);
            }
            return new Region(sprite.atlasLocation(), sprite.getU(x / spriteWidth), sprite.getV(y / spriteHeight),
                    sprite.getU((x + width) / spriteWidth), sprite.getV((y + height) / spriteHeight),
                    width / (float) height);
        }
        return new Region(location, x / (float) textureWidth, y / (float) textureHeight,
                (x + width) / (float) textureWidth, (y + height) / (float) textureHeight, width / (float) height);
    }
}
