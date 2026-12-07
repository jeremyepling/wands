//?if = 26.1.2 {
package net.nicguzzo.wands.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.nicguzzo.wands.client.camera.ArchitectsCamera;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(KeyboardHandler.class)
abstract class ArchitectsCameraKeyboardMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "handleDebugKeys", at = @At("HEAD"), cancellable = true)
    private void wandsBlockCameraDebugActions(CallbackInfoReturnable<Boolean> ci) {
        if (ArchitectsCamera.active()) ci.setReturnValue(true);
    }

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void wandsCameraEscape(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (window == minecraft.getWindow().handle() && event.key() == GLFW.GLFW_KEY_ESCAPE
                && action == GLFW.GLFW_PRESS && minecraft.screen == null && ArchitectsCamera.leave()) ci.cancel();
    }
}
//?}
