//?if = 26.1.2 {
package net.nicguzzo.wands.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.nicguzzo.wands.client.camera.ArchitectsCamera;
import net.nicguzzo.wands.items.ArchitectsCameraItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class ArchitectsCameraHandMixin {
    @Shadow public abstract void renderItem(LivingEntity entity, ItemStack item, ItemDisplayContext display,
                                           PoseStack pose, SubmitNodeCollector collector, int light);

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void wandsRaiseInstrument(AbstractClientPlayer player, float partialTick, float pitch,
                                     InteractionHand hand, float swing, ItemStack item, float equip,
                                     PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (!ArchitectsCamera.active()) return;
        ci.cancel();
        float raised = ArchitectsCamera.raising();
        if (raised == 0 || hand != InteractionHand.MAIN_HAND || !(item.getItem() instanceof ArchitectsCameraItem)) return;
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        float travel = (1 - raised) * (1 - raised);
        pose.pushPose();
        pose.translate((right ? 1 : -1) * travel * 0.45, -0.15 - travel * 0.5, -0.45 - travel * 0.35);
        pose.mulPose(Axis.YP.rotationDegrees((right ? -1 : 1) * 50 * raised));
        renderItem(player, item, right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                pose, collector, light);
        pose.popPose();
    }
}
//?}
