package com.AdamNew.dynamicwaters.network;

import com.AdamNew.dynamicwaters.RiverHeadLakes;
import net.minecraft.network.FriendlyByteBuf;
//? if >=1.20.5 {
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
//?}

public record SyncHeadLakePacket(double headX, double headZ, int water, RiverHeadLakes.HeadLake lake) implements Payload {
    //? if >=1.20.5 {
    public static final Type<SyncHeadLakePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("dynamicwaters", "sync_head_lake"));

    public static final StreamCodec<FriendlyByteBuf, SyncHeadLakePacket> STREAM_CODEC = StreamCodec.ofMember(
            SyncHeadLakePacket::write,
            SyncHeadLakePacket::new);
    //?}

    public SyncHeadLakePacket(FriendlyByteBuf buffer) {
        this(buffer.readDouble(), buffer.readDouble(), buffer.readInt(), RiverHeadLakes.HeadLake.read(buffer));
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeDouble(headX);
        buffer.writeDouble(headZ);
        buffer.writeInt(water);
        lake.write(buffer);
    }

    //? if >=1.20.5 {
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
    //?}
}
