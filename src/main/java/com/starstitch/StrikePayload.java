package com.starstitch;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Tells clients where to draw the finisher. */
public record StrikePayload(Vec3 center, double ground, List<Vec3> stars) implements CustomPacketPayload {
    public static final Type<StrikePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("starstitch", "strike"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StrikePayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                write(buf, p.center);
                buf.writeDouble(p.ground);
                buf.writeVarInt(p.stars.size());
                for (Vec3 v : p.stars) write(buf, v);
            },
            buf -> {
                Vec3 center = read(buf);
                double ground = buf.readDouble();
                int n = buf.readVarInt();
                List<Vec3> stars = new ArrayList<>();
                for (int i = 0; i < n; i++) stars.add(read(buf));
                return new StrikePayload(center, ground, stars);
            });

    private static void write(RegistryFriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 read(RegistryFriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
