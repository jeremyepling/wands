//?if = 26.1.2 {
package net.nicguzzo.wands.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.InteractionResult;
import net.nicguzzo.wands.client.camera.ArchitectsCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class ArchitectsCameraActionMixin {
    @Inject(method = {"destroyBlock", "startDestroyBlock", "continueDestroyBlock"}, at = @At("HEAD"), cancellable = true)
    private void wandsBlockCameraMining(CallbackInfoReturnable<Boolean> ci) {
        if (ArchitectsCamera.active()) ci.setReturnValue(false);
    }

    @Inject(method = {"useItem", "useItemOn", "interact"}, at = @At("HEAD"), cancellable = true)
    private void wandsBlockCameraUse(CallbackInfoReturnable<InteractionResult> ci) {
        if (ArchitectsCamera.active()) ci.setReturnValue(InteractionResult.FAIL);
    }

    @Inject(method = {"attack", "piercingAttack", "spectate", "handleContainerInput", "handlePlaceRecipe",
            "handleInventoryButtonClick", "handleCreativeModeItemAdd", "handleCreativeModeItemDrop",
            "handlePickItemFromBlock", "handlePickItemFromEntity", "handleSlotStateChanged"},
            at = @At("HEAD"), cancellable = true)
    private void wandsBlockCameraActions(CallbackInfo ci) {
        if (ArchitectsCamera.active()) ci.cancel();
    }
}
//?}
