//?if = 26.1.2 {
package net.nicguzzo.wands.mixin;

import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.nicguzzo.wands.client.camera.ArchitectsCamera;
import net.nicguzzo.wands.client.camera.CameraPlates;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class ArchitectsCameraRendererMixin {
    @Shadow @Final private CrossFrameResourcePool resourcePool;

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void wandsCameraFinishWorld(CallbackInfo ci) {
        CameraPlates.afterWorld(resourcePool);
    }

    @Inject(method = {"bobHurt", "bobView"}, at = @At("HEAD"), cancellable = true)
    private void wandsCameraSuppressPlayerEffects(CallbackInfo ci) {
        if (ArchitectsCamera.active()) ci.cancel();
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void wandsCameraHideHand(CallbackInfo ci) {
        if (ArchitectsCamera.active() && ArchitectsCamera.raising() == 0) ci.cancel();
    }

    @Redirect(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;renderScreenEffect(ZZFLnet/minecraft/client/renderer/SubmitNodeCollector;Z)V"))
    private void wandsCameraHidePlayerOverlays(ScreenEffectRenderer renderer, boolean sleeping, boolean firstPerson,
                                               float partialTick, SubmitNodeCollector collector, boolean hideGui) {
        if (!ArchitectsCamera.active()) renderer.renderScreenEffect(sleeping, firstPerson, partialTick, collector, hideGui);
    }

    @Inject(method = "shouldRenderBlockOutline", at = @At("HEAD"), cancellable = true)
    private void wandsCameraBlockOutline(CallbackInfoReturnable<Boolean> ci) {
        if (ArchitectsCamera.active()) ci.setReturnValue(false);
    }
}
//?}
