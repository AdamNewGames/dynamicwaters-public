package com.AdamNew.dynamicwaters.mixin.fabric;

//? if fabric && >=1.20.2 {
/*import com.AdamNew.dynamicwaters.DynamicWaters;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerChunkSender.class)
public class PlayerChunkSenderFabricMixin {
	@Inject(method = "sendChunk", at = @At("TAIL"))
	private static void dynamicwaters$onChunkSent(ServerGamePacketListenerImpl listener, ServerLevel level, LevelChunk chunk, CallbackInfo ci) {
		DynamicWaters.onChunkSent(listener.player, level, chunk);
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

@Mixin(value = ChunkMap.class, priority = 1100)
public class PlayerChunkSenderFabricMixin {
	@Inject(method = "playerLoadedChunk", at = @At("TAIL"))
	private void dynamicwaters$onChunkSent(ServerPlayer player, MutableObject<ClientboundLevelChunkWithLightPacket> packet, LevelChunk chunk,
			CallbackInfo ci) {
		DynamicWaters.onChunkSent(player, com.AdamNew.dynamicwaters.platform.Compat.level(player), chunk);
	}
}
*///?}
