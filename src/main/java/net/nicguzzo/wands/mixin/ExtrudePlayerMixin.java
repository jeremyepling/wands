package net.nicguzzo.wands.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.nicguzzo.wands.extrude.ExtrudeService;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class ExtrudePlayerMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void wandsEndInvalidExtrusion(CallbackInfo ci) {
        ExtrudeService.cancelIfChanged((ServerPlayer) (Object) this);
    }
}
