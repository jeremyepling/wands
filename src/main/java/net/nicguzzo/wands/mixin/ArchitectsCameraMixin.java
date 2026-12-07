//?if = 26.1.2 {
package net.nicguzzo.wands.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import net.nicguzzo.wands.client.camera.ArchitectsCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(Camera.class)
abstract class ArchitectsCameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow private boolean detached;

    @Inject(method = "alignWithEntity", at = @At("HEAD"), cancellable = true)
    private void wandsAlignCamera(float partialTick, CallbackInfo ci) {
        if (!ArchitectsCamera.active()) return;
        ArchitectsCamera.advanceFlight();
        Vec3 position = ArchitectsCamera.position();
        setPosition(position);
        setRotation(ArchitectsCamera.yaw(), ArchitectsCamera.pitch());
        detached = ArchitectsCamera.showPlayerAt(position);
        ci.cancel();
    }

    @Inject(method = "calculateFov", at = @At("HEAD"), cancellable = true)
    private void wandsCameraFov(float partialTick, CallbackInfoReturnable<Float> ci) {
        if (ArchitectsCamera.active()) ci.setReturnValue(ArchitectsCamera.fov());
    }

    @ModifyArgs(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setupPerspective(FFFFF)V"))
    private void wandsCameraAspect(Args args) {
        if (!ArchitectsCamera.active()) return;
        float height = args.get(4);
        float width = args.get(3);
        args.set(3, height * ArchitectsCamera.aspect(width / height));
    }
}
//?}
