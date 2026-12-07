package net.nicguzzo.wands.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.nicguzzo.wands.client.ChalkClient;
import net.nicguzzo.wands.client.ExtrudeClient;
import net.nicguzzo.wands.client.PaintClient;
import net.nicguzzo.wands.compat.Compat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseScrollMixin {
    @Shadow @Final private Minecraft minecraft;

    //?if = 26.1.2 {
    @org.spongepowered.asm.mixin.injection.Redirect(method = "turnPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void wandsTurnCamera(net.minecraft.client.player.LocalPlayer player, double x, double y) {
        if (net.nicguzzo.wands.client.camera.ArchitectsCamera.active()) net.nicguzzo.wands.client.camera.ArchitectsCamera.rotate(x, y);
        else player.turn(x, y);
    }
    //?}

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void wandsScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (window != Compat.getWindow() || vertical == 0 || minecraft.player == null || minecraft.level == null) return;
        //?if >=26.2 {
        /*if (minecraft.gui.screen() != null || minecraft.gui.overlay() != null) return;
        *///?}else{
        if (minecraft.screen != null || minecraft.getOverlay() != null) return;
        //?}
        //?if = 26.1.2 {
        if (net.nicguzzo.wands.client.camera.ArchitectsCamera.scroll(vertical)) {
            ci.cancel();
            return;
        }
        //?}
        if (PaintClient.scroll(minecraft, vertical) || ExtrudeClient.scroll(minecraft, vertical) || ChalkClient.scroll(minecraft, vertical)) ci.cancel();
    }
}
