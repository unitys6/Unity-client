package unity.networking.sense;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.world.level.block.Block;

/**
 * What a packet is about, where, and about which entity. Reads it and keeps nothing of it: chunks are large.
 * One is reused for every packet, so it belongs to one thread.
 */
final class PacketReading {
    static final int NONE = PacketLog.NONE;

    PacketKind kind;
    /** A block, an entity's type and the like, always a name that exists anyway; or null. */
    String what;
    int count, x, z, entity;
    /** About the player's own position, which is only known once the packet has been dealt with. */
    boolean self;
    /** Answers a request sent earlier: the block action it confirms, or -1. */
    int answers;
    /** For an answer that carries its own send time, the round trip in milliseconds, or -1. */
    int trip;

    void read(Packet<?> packet) {
        kind = PacketKind.OTHER;
        what = null;
        count = 0;
        x = z = entity = NONE;
        self = false;
        answers = trip = -1;
        switch (packet) {
            // Terrain
            case ClientboundLevelChunkWithLightPacket p -> chunk(PacketKind.CHUNK, p.getX(), p.getZ());
            case ClientboundForgetLevelChunkPacket p -> chunk(PacketKind.UNLOAD, p.pos().x, p.pos().z);
            case ClientboundSectionBlocksUpdatePacket p -> {
                chunk(PacketKind.SECTION, p.sectionPos.x(), p.sectionPos.z());
                count = p.positions.length;
            }
            case ClientboundLightUpdatePacket p -> {
                chunk(PacketKind.SECTION, p.getX(), p.getZ());
                what = "light";
            }
            case ClientboundBlockUpdatePacket p -> block(p.getPos(), p.getBlockState().getBlock());
            case ClientboundBlockEventPacket p -> block(p.getPos(), p.getBlock());
            case ClientboundBlockEntityDataPacket p -> {
                block(p.getPos(), null);
                var type = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(p.getType());
                what = type == null ? null : type.getPath();
            }
            case ClientboundBlockDestructionPacket p -> {
                block(p.getPos(), null);
                entity = p.getId();
                what = "cracks";
            }
            // Entities
            case ClientboundAddEntityPacket p -> {
                entity(PacketKind.SPAWN, p.getId());
                at(p.getX(), p.getZ());
                what = BuiltInRegistries.ENTITY_TYPE.getKey(p.getType()).getPath();
            }
            case ClientboundRemoveEntitiesPacket p -> {
                entity(PacketKind.REMOVE, p.getEntityIds().isEmpty() ? NONE : p.getEntityIds().getInt(0));
                count = p.getEntityIds().size();
            }
            case ClientboundMoveEntityPacket p -> entity(PacketKind.MOVE, p.entityId);
            case ClientboundRotateHeadPacket p -> entity(PacketKind.MOVE, p.entityId);
            case ClientboundEntityPositionSyncPacket p -> {
                entity(PacketKind.MOVE, p.id());
                at(p.values().position().x, p.values().position().z);
            }
            case ClientboundTeleportEntityPacket p -> entity(PacketKind.MOVE, p.id());
            case ClientboundSetEntityMotionPacket p -> entity(PacketKind.MOVE, p.getId());
            case ClientboundMoveMinecartPacket p -> entity(PacketKind.MOVE, p.entityId());
            case ClientboundSetEntityDataPacket p -> entity(PacketKind.ENTITY, p.id());
            case ClientboundSetEquipmentPacket p -> entity(PacketKind.ENTITY, p.getEntity());
            case ClientboundUpdateAttributesPacket p -> entity(PacketKind.ENTITY, p.getEntityId());
            case ClientboundUpdateMobEffectPacket p -> entity(PacketKind.ENTITY, p.getEntityId());
            case ClientboundRemoveMobEffectPacket p -> entity(PacketKind.ENTITY, p.entityId());
            case ClientboundAnimatePacket p -> entity(PacketKind.ENTITY, p.getId());
            case ClientboundHurtAnimationPacket p -> entity(PacketKind.ENTITY, p.id());
            case ClientboundDamageEventPacket p -> entity(PacketKind.ENTITY, p.entityId());
            case ClientboundEntityEventPacket p -> entity(PacketKind.ENTITY, p.entityId);
            case ClientboundSetPassengersPacket p -> entity(PacketKind.ENTITY, p.getVehicle());
            case ClientboundSetEntityLinkPacket p -> entity(PacketKind.ENTITY, p.getSourceId());
            case ClientboundTakeItemEntityPacket p -> entity(PacketKind.ENTITY, p.getItemId());
            // The player
            case ClientboundPlayerPositionPacket p -> self();
            case ClientboundPlayerRotationPacket p -> self();
            case ClientboundMoveVehiclePacket p -> self();
            case ServerboundMovePlayerPacket p -> self();
            case ServerboundMoveVehiclePacket p -> self();
            case ServerboundAcceptTeleportationPacket p -> self();
            case ClientboundRespawnPacket p -> {
                kind = PacketKind.DIMENSION;
                what = p.commonPlayerSpawnInfo().dimension().identifier().getPath();
            }
            case ClientboundLoginPacket p -> {
                kind = PacketKind.DIMENSION;
                what = p.commonPlayerSpawnInfo().dimension().identifier().getPath();
            }
            // Latency
            case ClientboundPongResponsePacket p -> {
                kind = PacketKind.LATENCY;
                trip = (int) Math.max(0, Math.min(60_000, net.minecraft.util.Util.getMillis() - p.time()));
            }
            case ClientboundBlockChangedAckPacket p -> {
                kind = PacketKind.LATENCY;
                answers = p.sequence();
            }
            case ClientboundKeepAlivePacket p -> kind = PacketKind.LATENCY;
            case ClientboundPingPacket p -> kind = PacketKind.LATENCY;
            case ServerboundKeepAlivePacket p -> kind = PacketKind.LATENCY;
            case ServerboundPongPacket p -> kind = PacketKind.LATENCY;
            case ServerboundPingRequestPacket p -> kind = PacketKind.LATENCY;
            // What the player does to the world
            case ServerboundPlayerActionPacket p -> block(p.getPos(), null);
            case ServerboundUseItemOnPacket p -> block(p.getHitResult().getBlockPos(), null);
            // Things with a place that fit nowhere else
            case ClientboundLevelEventPacket p -> at(p.getPos().getX(), p.getPos().getZ());
            case ClientboundSoundPacket p -> {
                at(p.getX(), p.getZ());
                what = p.getSound().value().location().getPath();
            }
            case ClientboundSoundEntityPacket p -> {
                entity = p.getId();
                what = p.getSound().value().location().getPath();
            }
            case ClientboundLevelParticlesPacket p -> at(p.getX(), p.getZ());
            case ClientboundExplodePacket p -> at(p.center().x, p.center().z);
            default -> {}
        }
    }

    /** The number the server will confirm this action with, or -1. */
    static int sequence(Packet<?> packet) {
        return switch (packet) {
            case ServerboundPlayerActionPacket p -> p.getSequence();
            case ServerboundUseItemOnPacket p -> p.getSequence();
            case ServerboundUseItemPacket p -> p.getSequence();
            default -> -1;
        };
    }

    private void chunk(PacketKind kind, int cx, int cz) {
        this.kind = kind;
        x = cx;
        z = cz;
    }

    private void at(double bx, double bz) {
        if (!Double.isFinite(bx) || !Double.isFinite(bz)) return;
        x = (int) Math.floor(bx) >> 4;
        z = (int) Math.floor(bz) >> 4;
    }

    private void block(BlockPos pos, Block block) {
        chunk(PacketKind.BLOCK, pos.getX() >> 4, pos.getZ() >> 4);
        count = 1;
        if (block != null) what = BuiltInRegistries.BLOCK.getKey(block).getPath();
    }

    private void entity(PacketKind kind, int id) {
        this.kind = kind;
        entity = id;
    }

    private void self() {
        kind = PacketKind.POSITION;
        self = true;
    }
}
