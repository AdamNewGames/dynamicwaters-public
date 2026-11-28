package com.AdamNew.dynamicwaters.network;

import net.minecraft.network.FriendlyByteBuf;
//? if >=1.20.5 {
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
//?}
import com.AdamNew.dynamicwaters.river.RiverGraphEdge;
import java.util.ArrayList;
import java.util.List;

public record SyncMainRiversPacket(int regionX, int regionZ, List<RiverGraphEdge> edges) implements Payload {
    //? if >=1.20.5 {
    public static final Type<SyncMainRiversPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("dynamicwaters", "sync_main_rivers"));

    public static final StreamCodec<FriendlyByteBuf, SyncMainRiversPacket> STREAM_CODEC = StreamCodec.ofMember(
        SyncMainRiversPacket::write,
        SyncMainRiversPacket::new
    );
    //?}

    public SyncMainRiversPacket(FriendlyByteBuf buffer) {
        this(
            buffer.readInt(),
            buffer.readInt(),
            readEdges(buffer)
        );
    }

    private static List<RiverGraphEdge> readEdges(FriendlyByteBuf buffer) {
        int edgeCount = buffer.readInt();
        List<RiverGraphEdge> edges = new ArrayList<>(edgeCount);
        final int[] heads = new int[edgeCount];

        for (int i = 0; i < edgeCount; i++) {
            heads[i] = buffer.readInt();
            int width = buffer.readInt();
            boolean sourceEdge = buffer.readBoolean();
            int cachedDrainWidth = buffer.readInt();
            boolean delta = buffer.readBoolean();
            boolean deltaMain = buffer.readBoolean();
            double flareRadius = buffer.readDouble();
            double flareLength = buffer.readDouble();
            double tipLength = buffer.readDouble();

            double sourceX = buffer.readDouble();
            double sourceZ = buffer.readDouble();
            double drainX = buffer.readDouble();
            double drainZ = buffer.readDouble();

            int segmentCount = buffer.readInt();
            double[] fractalSegments = new double[segmentCount];
            for (int j = 0; j < segmentCount; j++) {
                fractalSegments[j] = buffer.readDouble();
            }
            double fractalNorm = buffer.readDouble();

            RiverGraphEdge edge = new RiverGraphEdge(
                width, sourceEdge, cachedDrainWidth, delta, deltaMain, flareRadius, flareLength, tipLength,
                sourceX, sourceZ, drainX, drainZ,
                fractalSegments, fractalNorm
            );
            edges.add(edge);
        }

        for (int i = 0; i < edgeCount; i++) {
            if (heads[i] >= 0 && heads[i] < edgeCount) edges.get(i).taperFrom(edges.get(heads[i]));
        }
        return edges;
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeInt(this.regionX);
        buffer.writeInt(this.regionZ);
        buffer.writeInt(this.edges.size());
        final java.util.Map<RiverGraphEdge, Integer> index = new java.util.IdentityHashMap<>();
        for (int i = 0; i < this.edges.size(); i++) index.put(this.edges.get(i), i);

        for (RiverGraphEdge edge : this.edges) {
            final Integer head = edge.headEdge() == null ? null : index.get(edge.headEdge());
            buffer.writeInt(head == null ? -1 : head);
            buffer.writeInt(edge.width);
            buffer.writeBoolean(edge.sourceEdge());
            buffer.writeInt(edge.drainEdge() == null ? edge.width : edge.drainEdge().width);
            buffer.writeBoolean(edge.delta());
            buffer.writeBoolean(edge.deltaMain());
            buffer.writeDouble(edge.flareRadius());
            buffer.writeDouble(edge.flareLength());
            buffer.writeDouble(edge.tipLength());

            buffer.writeDouble(edge.source().x());
            buffer.writeDouble(edge.source().y());
            buffer.writeDouble(edge.drain().x());
            buffer.writeDouble(edge.drain().y());

            double[] segments = edge.fractal().segments;
            buffer.writeInt(segments.length);
            for (int j = 0; j < segments.length; j++) {
                buffer.writeDouble(segments[j]);
            }
            buffer.writeDouble(edge.fractal().getNorm());
        }
    }

    //? if >=1.20.5 {
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
    //?}
}
