//?if = 26.1.2 {
package net.nicguzzo.wands.mixin;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.nicguzzo.wands.client.camera.ArchitectsCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class ArchitectsCameraPlayerInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void wandsCameraLeavePlayerInputIdle(CallbackInfo ci) {
        if (ArchitectsCamera.active()) {
            keyPresses = Input.EMPTY;
            moveVector = Vec2.ZERO;
        }
    }
}
//?}
