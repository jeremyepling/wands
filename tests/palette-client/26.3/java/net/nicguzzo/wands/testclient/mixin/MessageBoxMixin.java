package net.nicguzzo.wands.testclient.mixin;

import com.mojang.blaze3d.platform.MessageBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Surface startup errors in the test log before SDL waits for a desktop user to dismiss them. */
@Mixin(MessageBox.class)
abstract class MessageBoxMixin {
    @Inject(method = "error", at = @At("HEAD"))
    private static void failOnError(String message, CallbackInfo callback) {
        throw new AssertionError(message);
    }

    @Inject(method = "errorWithContinue", at = @At("HEAD"))
    private static void failOnPrompt(String message, CallbackInfoReturnable<Boolean> callback) {
        throw new AssertionError(message);
    }
}
