//?if = 26.1.2 {
package net.nicguzzo.wands.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class ArchitectsCameraInputMixin {
    @Inject(method = "setScreen", at = @At("HEAD"))
    private void wandsCameraScreenChanged(net.minecraft.client.gui.screens.Screen screen, CallbackInfo ci) {
        net.nicguzzo.wands.client.camera.ArchitectsCamera.screenOpened(screen);
    }

    @Inject(method = "handleKeybinds", at = @At("HEAD"), cancellable = true)
    private void wandsCameraInput(CallbackInfo ci) {
        if (net.nicguzzo.wands.client.camera.ArchitectsCamera.active()) {
            net.nicguzzo.wands.client.camera.ArchitectsCamera.input((Minecraft) (Object) this);
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void wandsUseCamera(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (net.nicguzzo.wands.client.camera.ArchitectsCamera.use(client)) {
            ci.cancel();
        }
    }
}
//?}
