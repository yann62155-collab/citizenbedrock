package fr.citizen.bedrock.mixin;

import fr.citizen.bedrock.BedrockPlayers;
import fr.citizen.bedrock.remap.RemapTables;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Casse des blocs pour les joueurs console : la console croit parfois qu'un bloc moddé se casse d'un coup
 * (il est affiché sous un bloc vanilla fragile). Le serveur termine alors la casse lui-même, au bon rythme,
 * comme quand un joueur PC relâche le clic un peu tôt.
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {
    @Shadow @Final protected ServerPlayer player;
    @Shadow protected ServerLevel level;
    @Shadow private boolean isDestroyingBlock;
    @Shadow private BlockPos destroyPos;
    @Shadow private int destroyProgressStart;
    @Shadow private boolean hasDelayedDestroy;
    @Shadow private BlockPos delayedDestroyPos;
    @Shadow private int delayedTickStart;

    @Inject(method = "handleBlockBreakAction", at = @At("TAIL"))
    private void citizenbedrock$finishConsoleBreak(BlockPos pos, ServerboundPlayerActionPacket.Action action, Direction face,
                                                   int maxBuildHeight, int sequence, CallbackInfo ci) {
        if (action != ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK || !isDestroyingBlock || hasDelayedDestroy) return;
        if (!pos.equals(destroyPos) || !BedrockPlayers.isBedrock(player)) return;
        BlockState real = level.getBlockState(pos);
        BlockState shown = RemapTables.vanillaState(real);
        if (shown == real) return;
        // le bloc affiché se casse instantanément sur console : la console n'enverra pas la fin de la casse
        if (shown.getDestroySpeed(level, pos) != 0f) return;
        isDestroyingBlock = false;
        hasDelayedDestroy = true;
        delayedDestroyPos = pos;
        delayedTickStart = destroyProgressStart;
    }
}
