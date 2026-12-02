package net.clanimg.blueprint.mixin;

import net.clanimg.blueprint.ImgBlueprintClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Block-Update vom Server – erst damit gilt eine eigene Aktion als bestätigt (Prompt §4.2:
 * keine reine Client-Vorhersage erfassen). Wird auch für Mehrfach-Updates eines Chunks aufgerufen.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
	@Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
	private void imgBlueprint$onServerBlockState(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
		var tracker = ImgBlueprintClient.tracker();
		if (tracker != null) {
			tracker.onServerBlockState((ClientLevel) (Object) this, pos, state);
		}
	}
}
