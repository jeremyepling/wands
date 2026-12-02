package net.nicguzzo.wands.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.nicguzzo.wands.client.ChalkClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class ChalkInputMixin {
    @Shadow public MultiPlayerGameMode gameMode;

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void wandsUseChalk(CallbackInfo ci) {
        if (ChalkClient.use((Minecraft) (Object) this)) ci.cancel();
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void wandsEraseChalk(CallbackInfoReturnable<Boolean> ci) {
        if (ChalkClient.attack((Minecraft) (Object) this)) ci.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void wandsPreventChalkMining(boolean held, CallbackInfo ci) {
        if (held && ChalkClient.blocksMining((Minecraft) (Object) this)) {
            if (gameMode != null) gameMode.stopDestroyBlock();
            ci.cancel();
        }
    }
}
