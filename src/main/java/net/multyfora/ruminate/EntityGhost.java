package net.multyfora.ruminate;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import com.mojang.authlib.GameProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

public final class EntityGhost {

    private record Look(String key, GameProfile profile, Supplier<PlayerSkin> skin) {
    }

    private final EntityType<?> type;
    @Nullable
    private final Look look;
    private final List<Consumer<Entity>> setup = new ArrayList<>();
    private final List<Consumer<Entity>> update = new ArrayList<>();
    @Nullable
    private CompoundTag nbt;
    @Nullable
    private Pose pose;
    private final Map<String, Integer> animations = new LinkedHashMap<>();
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    private float walking;
    private int swingEvery;
    private float yaw;
    private boolean facePlayer;
    private boolean lookAtPlayer;
    private float scale = 1.0F;
    private boolean frozen;
    private boolean particles;
    private boolean baby;
    private boolean crouching;

    private EntityGhost(EntityType<?> type, @Nullable Look look) {
        this.type = Objects.requireNonNull(type);
        this.look = look;
    }

    public static EntityGhost of(EntityType<?> type) {
        if (type == EntityType.PLAYER) {
            return player();
        }
        return new EntityGhost(type, null);
    }

    @SuppressWarnings("unchecked")
    public static <T extends Entity> EntityGhost of(EntityType<T> type, Consumer<? super T> setup) {
        return of(type).setup(entity -> ((Consumer<Entity>) setup).accept(entity));
    }

    public static EntityGhost player() {
        Minecraft mc = Minecraft.getInstance();
        GameProfile own = mc.getGameProfile();
        GameProfile profile = new GameProfile(UUID.randomUUID(), own.getName());
        return new EntityGhost(EntityType.PLAYER, new Look("self", profile,
                () -> mc.player != null ? mc.player.getSkin() : DefaultPlayerSkin.get(own)));
    }

    public static EntityGhost player(GameProfile profile) {
        Objects.requireNonNull(profile);
        GameProfile shown = new GameProfile(UUID.randomUUID(), profile.getName());
        return new EntityGhost(EntityType.PLAYER, new Look("profile:" + profile.getId(), shown,
                () -> Minecraft.getInstance().getSkinManager().getInsecureSkin(profile)));
    }

    public static EntityGhost player(String name) {
        Objects.requireNonNull(name);
        CompletableFuture<Optional<GameProfile>> lookup = SkullBlockEntity.fetchGameProfile(name);
        UUID offline = UUIDUtil.createOfflinePlayerUUID(name);
        PlayerSkin fallback = DefaultPlayerSkin.get(offline);
        GameProfile shown = new GameProfile(UUID.randomUUID(), name);
        return new EntityGhost(EntityType.PLAYER, new Look("name:" + name, shown,
                () -> lookup.getNow(Optional.empty())
                        .map(profile -> Minecraft.getInstance().getSkinManager().getInsecureSkin(profile))
                        .orElse(fallback)));
    }

    public static EntityGhost player(ResourceLocation skin, boolean slim) {
        PlayerSkin fixed = new PlayerSkin(Objects.requireNonNull(skin), null, null, null,
                slim ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, false);
        GameProfile shown = new GameProfile(UUID.randomUUID(), "ghost");
        return new EntityGhost(EntityType.PLAYER, new Look("skin:" + skin + ":" + slim, shown, () -> fixed));
    }

    @SuppressWarnings("unchecked")
    public EntityGhost setup(Consumer<? super Entity> setup) {
        this.setup.add((Consumer<Entity>) Objects.requireNonNull(setup));
        return this;
    }

    @SuppressWarnings("unchecked")
    public EntityGhost update(Consumer<? super Entity> update) {
        this.update.add((Consumer<Entity>) Objects.requireNonNull(update));
        return this;
    }

    public EntityGhost nbt(CompoundTag tag) {
        nbt = tag.copy();
        return this;
    }

    public EntityGhost pose(Pose pose) {
        this.pose = Objects.requireNonNull(pose);
        return this;
    }

    public EntityGhost animation(String name) {
        return animation(name, 0);
    }

    public EntityGhost animation(String name, int everyTicks) {
        animations.put(Objects.requireNonNull(name), Math.max(0, everyTicks));
        return this;
    }

    public EntityGhost walking() {
        return walking(0.6F);
    }

    public EntityGhost walking(float speed) {
        walking = Math.max(0.0F, speed);
        return this;
    }

    public EntityGhost swinging() {
        return swinging(20);
    }

    public EntityGhost swinging(int everyTicks) {
        swingEvery = Math.max(1, everyTicks);
        return this;
    }

    public EntityGhost crouching() {
        crouching = true;
        return pose(Pose.CROUCHING);
    }

    public EntityGhost baby() {
        baby = true;
        return this;
    }

    public EntityGhost holding(ItemStack stack) {
        return equip(EquipmentSlot.MAINHAND, stack);
    }

    public EntityGhost equip(EquipmentSlot slot, ItemStack stack) {
        equipment.put(Objects.requireNonNull(slot), stack.copy());
        return this;
    }

    public EntityGhost yaw(float degrees) {
        yaw = degrees;
        return this;
    }

    public EntityGhost facing(Direction direction) {
        return yaw(direction.toYRot());
    }

    public EntityGhost lookAtPlayer() {
        lookAtPlayer = true;
        return this;
    }

    public EntityGhost facePlayer() {
        facePlayer = true;
        lookAtPlayer = true;
        return this;
    }

    public EntityGhost scale(float scale) {
        this.scale = Math.max(0.01F, scale);
        return this;
    }

    public EntityGhost frozen() {
        frozen = true;
        return this;
    }

    public EntityGhost particles() {
        particles = true;
        return this;
    }

    public EntityType<?> type() {
        return type;
    }

    public boolean isPlayer() {
        return look != null;
    }

    public float scale() {
        return scale;
    }

    EntityDimensions dimensions() {
        EntityDimensions base = type.getDimensions().scale(scale);
        return baby ? base.scale(0.5F) : base;
    }

    Object identity() {
        return List.of(type, look != null ? look.key() : "", nbt != null ? nbt : "", baby);
    }

    @Nullable
    Entity create(ClientLevel level) {
        if (look != null) {
            return new GhostPlayer(level, look.profile(), look.skin());
        }
        return type.create(level);
    }

    void prepare(Entity entity) {
        if (nbt != null) {
            CompoundTag merged = entity.saveWithoutId(new CompoundTag());
            merged.merge(nbt);
            entity.load(merged);
        }
        if (baby && entity instanceof Mob mob) {
            mob.setBaby(true);
        }
        for (Consumer<Entity> step : setup) {
            step.accept(entity);
        }
    }

    void refresh(Entity entity) {
        if (entity instanceof LivingEntity living) {
            for (Map.Entry<EquipmentSlot, ItemStack> worn : equipment.entrySet()) {
                if (!ItemStack.matches(living.getItemBySlot(worn.getKey()), worn.getValue())) {
                    living.setItemSlot(worn.getKey(), worn.getValue().copy());
                }
            }
        }
        if (crouching) {
            entity.setShiftKeyDown(true);
        }
        if (pose != null && entity.getPose() != pose) {
            entity.setPose(pose);
        }
        for (Consumer<Entity> step : update) {
            step.accept(entity);
        }
    }

    Map<String, Integer> animations() {
        return animations;
    }

    float walkingSpeed() {
        return walking;
    }

    int swingEvery() {
        return swingEvery;
    }

    float yaw() {
        return yaw;
    }

    boolean facesPlayer() {
        return facePlayer;
    }

    boolean looksAtPlayer() {
        return lookAtPlayer;
    }

    boolean ticks() {
        return !frozen;
    }

    boolean keepsParticles() {
        return particles;
    }
}
