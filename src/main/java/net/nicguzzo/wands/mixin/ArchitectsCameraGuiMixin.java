//?if = 26.1.2 {
package net.nicguzzo.wands.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.nicguzzo.wands.client.camera.ArchitectsCamera;
import net.nicguzzo.wands.client.camera.CameraOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class ArchitectsCameraGuiMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void wandsCameraHud(GuiGraphicsExtractor gui, DeltaTracker delta, CallbackInfo ci) {
        if (ArchitectsCamera.active()) {
            CameraOverlay.render(gui);
            ci.cancel();
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void wandsCameraSelector(GuiGraphicsExtractor gui, DeltaTracker delta, CallbackInfo ci) {
        if (!ArchitectsCamera.active()) CameraOverlay.render(gui);
    }
}
//?}
