package net.nicguzzo.wands.mixin;

import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.nicguzzo.wands.extrude.ExtrudeService;
import net.nicguzzo.wands.paint.PaintService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ExtrudeSlotMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handleSetCarriedItem", at = @At("TAIL"))
    private void wandsEndExtrusionOnSlotChange(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        ExtrudeService.cancelIfChanged(player);
        PaintService.cancelIfChanged(player);
    }
}
