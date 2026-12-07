package net.nicguzzo.wands.mixin;

import net.minecraft.client.Minecraft;
//?if <1.21.11 {
/*import net.minecraft.client.color.item.ItemColors;
import net.nicguzzo.wands.WandsMod;
import net.nicguzzo.wands.items.ChalkItem;
import org.spongepowered.asm.mixin.Final;
*///?}
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.nicguzzo.wands.client.ChalkClient;
import net.nicguzzo.wands.client.ExtrudeClient;
import net.nicguzzo.wands.client.PaintClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class ChalkInputMixin {
    @Shadow public MultiPlayerGameMode gameMode;

    //?if <1.21.11 {
    /*@Shadow @Final private ItemColors itemColors;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void wandsRegisterChalkTint(CallbackInfo ci) {
        itemColors.register((stack, layer) -> 0xFF000000 | ChalkItem.color(stack).itemTint(),
                net.nicguzzo.wands.compat.Compat.getItemById(WandsMod.MOD_ID + ":" + WandsMod.chalk_str));
    }
    *///?}

    //?if = 26.1.2 {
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
    //?}

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void wandsUseChalk(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        //?if = 26.1.2 {
        if (net.nicguzzo.wands.client.camera.ArchitectsCamera.use(client)) {
            ci.cancel();
            return;
        }
        //?}
        if (PaintClient.use(client) || ExtrudeClient.use(client) || ChalkClient.use(client)) ci.cancel();
    }

    //?if >=26.1 {
    @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
    //?}else{
    /*@Inject(method = "pickBlock", at = @At("HEAD"), cancellable = true)
    *///?}
    private void wandsPickWithBuildingTool(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (PaintClient.openPalette(client) || ChalkClient.sample(client)) ci.cancel();
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void wandsEraseChalk(CallbackInfoReturnable<Boolean> ci) {
        if (ChalkClient.attack((Minecraft) (Object) this)) ci.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void wandsPreventChalkMining(boolean held, CallbackInfo ci) {
        if (held && ChalkClient.blocksMining((Minecraft) (Object) this)) {
            if (gameMode != null) gameMode.stopDestroyBlock();
            ci.cancel();
        }
    }
}
