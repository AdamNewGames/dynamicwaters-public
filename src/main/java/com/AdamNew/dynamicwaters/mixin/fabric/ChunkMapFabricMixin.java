package com.AdamNew.dynamicwaters.mixin.fabric;

//? if fabric && >=1.20.2 {
/*import com.AdamNew.dynamicwaters.DynamicWaters;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public class ChunkMapFabricMixin {
	@Inject(method = "markChunkPendingToSend(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At("TAIL"))
	private static void dynamicwaters$onChunkWatch(ServerPlayer player, LevelChunk chunk, CallbackInfo ci) {
		DynamicWaters.ModEvents.onChunkWatch(player, com.AdamNew.dynamicwaters.platform.Compat.level(player), chunk.getPos().x, chunk.getPos().z);
	}
}
*///?} else if fabric {
/*import com.AdamNew.dynamicwaters.DynamicWaters;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public class ChunkMapFabricMixin {
	@Inject(method = "playerLoadedChunk", at = @At("TAIL"))
	private void dynamicwaters$onChunkWatch(ServerPlayer player, MutableObject<ClientboundLevelChunkWithLightPacket> packet, LevelChunk chunk,
			CallbackInfo ci) {
		DynamicWaters.ModEvents.onChunkWatch(player, com.AdamNew.dynamicwaters.platform.Compat.level(player), chunk.getPos().x, chunk.getPos().z);
	}
}
*///?}
