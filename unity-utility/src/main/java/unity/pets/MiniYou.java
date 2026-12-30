package unity.pets;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import unity.UnityClient;

/** A small copy of yourself: your skin, and whatever you wear and hold. It's never part of the world, only drawn. */
public final class MiniYou extends RemotePlayer {
    private boolean sits;

    MiniYou(ClientLevel level) {
        super(level, UnityClient.mc().player.getGameProfile());
    }

    /** Somebody else every time you've died, and nobody for a moment when you leave. */
    private static LocalPlayer you() {
        return UnityClient.mc().player;
    }

    void sits(boolean sits) {
        this.sits = sits;
    }

    @Override
    public PlayerSkin getSkin() {
        return you() == null ? super.getSkin() : you().getSkin();
    }

    @Override
    public boolean isModelPartShown(PlayerModelPart part) {
        // A cape needs somebody who really moves.
        return part != PlayerModelPart.CAPE && you() != null && you().isModelPartShown(part);
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return you() == null ? ItemStack.EMPTY : you().getItemBySlot(slot);
    }

    @Override
    public HumanoidArm getMainArm() {
        return you() == null ? HumanoidArm.RIGHT : you().getMainArm();
    }

    @Override
    public boolean isPassenger() {
        return sits;
    }

    @Override
    public boolean isSpectator() {
        return false;
    }

    @Override
    public boolean shouldShowName() {
        return isCustomNameVisible();
    }

    @Override
    public Component getDisplayName() {
        return getCustomName() == null ? super.getDisplayName() : getCustomName();
    }
}
