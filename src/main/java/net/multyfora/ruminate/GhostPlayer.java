package net.multyfora.ruminate;

import java.util.function.Supplier;

import com.mojang.authlib.GameProfile;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;

final class GhostPlayer extends RemotePlayer {

    private final Supplier<PlayerSkin> skin;

    GhostPlayer(ClientLevel level, GameProfile profile, Supplier<PlayerSkin> skin) {
        super(level, profile);
        this.skin = skin;
        getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7F);
    }

    @Override
    public PlayerSkin getSkin() {
        return skin.get();
    }

    @Override
    public boolean isSpectator() {
        return false;
    }

    @Override
    public boolean isCreative() {
        return false;
    }

    @Override
    protected void pushEntities() {
    }
}
