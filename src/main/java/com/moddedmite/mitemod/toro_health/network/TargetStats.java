package com.moddedmite.mitemod.toro_health.network;

import moddedmite.rustedironcore.network.Network;
import moddedmite.rustedironcore.network.Packet;
import moddedmite.rustedironcore.network.PacketByteBuf;
import moddedmite.rustedironcore.network.PacketReader;
import net.minecraft.Entity;
import net.minecraft.EntityLivingBase;
import net.minecraft.EntityPlayer;
import net.minecraft.Minecraft;
import net.minecraft.PotionEffect;
import net.minecraft.ResourceLocation;
import net.minecraft.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * 向服务端请求目标生物的药水效果，客户端默认带有兜底读取。
 */
public final class TargetStats {

    private static final int MAX_EFFECTS = 32;
    private static final ResourceLocation REQUEST_CHANNEL = new ResourceLocation("toro_health", "effect_request");
    private static final ResourceLocation REPLY_CHANNEL = new ResourceLocation("toro_health", "effect_reply");
    private static final Comparator<Effect> EFFECT_ORDER = Comparator.comparingInt(Effect::id);
    private static final Map<ServerPlayer, Integer> LAST_REQUEST_TICK = new WeakHashMap<>();

    private static Consumer<Reply> receiver = reply -> {
    };
    private static EntityLivingBase target;
    private static Reply reply;
    private static int replyTick;
    private static int tick;
    private static int nextRequest;
    private static int sequence;

    private TargetStats() {
    }

    public static void register() {
        receiver = TargetStats::receive;
        PacketReader.registerServerPacketReader(REQUEST_CHANNEL, Request::new);
        PacketReader.registerClientPacketReader(REPLY_CHANNEL, Reply::new);
    }

    public static void onClientTick(Minecraft mc) {
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            clearTarget();
            return;
        }

        tick++;
        EntityLivingBase pointed = mc.pointedEntityLiving;
        if (pointed == null || pointed == mc.thePlayer || !pointed.isEntityAlive()) return;

        if (pointed != target) {
            target = pointed;
            reply = null;
            nextRequest = tick;
        }

        if (tick >= nextRequest) {
            nextRequest = tick + 10;
            Network.sendToServer(new Request(target.entityId, ++sequence));
        }
    }

    public static List<Effect> effectsFor(EntityLivingBase entity) {
        if (reply != null && entity != null && entity.entityId == reply.entityId()) {
            return reply.effects();
        }
        return clientEffects(entity);
    }

    public static boolean usingReply(EntityLivingBase entity) {
        return reply != null && entity != null && entity.entityId == reply.entityId();
    }

    public static int elapsedTicks() {
        return reply == null ? 0 : tick - replyTick;
    }

    private static void receive(Reply incoming) {
        if (target != null && target.entityId == incoming.entityId() && incoming.sequence() == sequence) {
            reply = incoming;
            replyTick = tick;
        }
    }

    private static void clearTarget() {
        target = null;
        reply = null;
    }

    private static List<Effect> clientEffects(EntityLivingBase entity) {
        if (entity == null) return List.of();

        List<Effect> effects = new ArrayList<>();
        for (Object value : entity.getActivePotionEffects()) {
            if (!(value instanceof PotionEffect)) continue;
            PotionEffect effect = (PotionEffect) value;
            if (effect.getDuration() <= 0) continue;
            effects.add(new Effect(effect.getPotionID(), effect.getAmplifier(), effect.getDuration()));
            if (effects.size() >= MAX_EFFECTS) break;
        }
        effects.sort(EFFECT_ORDER);
        return effects;
    }

    private static void handleRequest(EntityPlayer player, Request request) {
        if (!(player instanceof ServerPlayer)) return;
        ServerPlayer serverPlayer = (ServerPlayer) player;
        if (!serverPlayer.isEntityAlive()) return;

        Integer lastRequest = LAST_REQUEST_TICK.get(serverPlayer);
        if (lastRequest != null && serverPlayer.ticksExisted - lastRequest < 5) return;
        LAST_REQUEST_TICK.put(serverPlayer, serverPlayer.ticksExisted);

        Entity entity = serverPlayer.worldObj.getEntityByID(request.entityId());
        if (!(entity instanceof EntityLivingBase)) return;
        EntityLivingBase living = (EntityLivingBase) entity;
        if (living == serverPlayer || !living.isEntityAlive()) return;
        if (living.isInvisibleToPlayer(serverPlayer)) return;
        if (serverPlayer.getDistanceSqToEntity(living) > 3600.0D) return;
        if (!living.canEntityBeSeenFrom(serverPlayer.posX, serverPlayer.getEyePosY(), serverPlayer.posZ, 60.0D, false)) {
            return;
        }

        Network.sendToClient(serverPlayer, new Reply(request.entityId(), request.sequence(), clientEffects(living)));
    }

    public record Effect(int id, int amplifier, int duration) {
    }

    public record Request(int entityId, int sequence) implements Packet {

        public Request(PacketByteBuf buf) {
            this(buf.readInt(), buf.readInt());
        }

        @Override
        public void write(PacketByteBuf buf) {
            buf.writeInt(entityId);
            buf.writeInt(sequence);
        }

        @Override
        public void apply(EntityPlayer player) {
            handleRequest(player, this);
        }

        @Override
        public ResourceLocation getChannel() {
            return REQUEST_CHANNEL;
        }
    }

    public record Reply(int entityId, int sequence, List<Effect> effects) implements Packet {

        public Reply(PacketByteBuf buf) {
            this(buf.readInt(), buf.readInt(), readEffects(buf));
        }

        private static List<Effect> readEffects(PacketByteBuf buf) {
            int count = buf.readUnsignedByte();
            if (count > MAX_EFFECTS) {
                throw new IllegalArgumentException("Too many ToroHealth potion effects");
            }

            List<Effect> effects = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                effects.add(new Effect(buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readInt()));
            }
            effects.sort(EFFECT_ORDER);
            return effects;
        }

        @Override
        public void write(PacketByteBuf buf) {
            buf.writeInt(entityId);
            buf.writeInt(sequence);
            buf.writeByte(effects.size());
            for (Effect effect : effects) {
                buf.writeByte(effect.id());
                buf.writeByte(effect.amplifier());
                buf.writeInt(effect.duration());
            }
        }

        @Override
        public void apply(EntityPlayer player) {
            receiver.accept(this);
        }

        @Override
        public ResourceLocation getChannel() {
            return REPLY_CHANNEL;
        }
    }
}
