package net.nicguzzo.wands.testclient.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.nicguzzo.wands.testclient.PaletteClientTest;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(InputConstants.class)
abstract class InputConstantsMixin {
    @Inject(method = "isKeyDown", at = @At("HEAD"), cancellable = true)
    private static void holdShiftForTheTest(Window window, int key, CallbackInfoReturnable<Boolean> callback) {
        if (key == GLFW.GLFW_KEY_LEFT_SHIFT && PaletteClientTest.holdingShift()) callback.setReturnValue(true);
    }
}
