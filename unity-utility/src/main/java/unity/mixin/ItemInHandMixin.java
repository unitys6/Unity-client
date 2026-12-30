package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import unity.UnityClient;
import unity.modules.render.Knives;
import unity.modules.render.RealHands;
import unity.modules.render.ViewModel;
import unity.rendering.items.Showing;

/** View Model and Knives: the hands' place in first person, and how they hit. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandMixin {
    @Unique
    private static int unity$side(AbstractClientPlayer player, InteractionHand hand) {
        return (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT) ? 1 : -1;
    }

    @ModifyVariable(method = "renderArmWithItem", at = @At("HEAD"), argsOnly = true, ordinal = 3)
    private float unity$lowered(float lowered, AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing, ItemStack item) {
        if (!UnityClient.ready()) return lowered;
        var modules = UnityClient.get().modules;
        return modules.get(Knives.class).lowered(hand, item, modules.get(ViewModel.class).lowered(hand, item, lowered));
    }

    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void unity$place(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing, ItemStack item, float lowered, PoseStack pose,
                             SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (!UnityClient.ready()) return;
        var modules = UnityClient.get().modules;
        modules.get(RealHands.class).begin(pose);
        modules.get(ViewModel.class).place(pose, hand, item, unity$side(player, hand));
        Showing.place(pose, hand, unity$side(player, hand));
        UnityClient.get().modules.get(Knives.class).hold(hand, item, swing);
    }

    @Inject(method = "swingArm", at = @At("HEAD"), cancellable = true)
    private void unity$swing(float progress, PoseStack pose, int side, HumanoidArm arm, CallbackInfo ci) {
        if (UnityClient.ready() && (UnityClient.get().modules.get(Knives.class).cutting() || UnityClient.get().modules.get(ViewModel.class).swing(pose, progress, side))) ci.cancel();
    }

    @WrapOperation(method = "renderPlayerArm", at = {
        @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/player/AvatarRenderer;renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V"),
        @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/player/AvatarRenderer;renderLeftHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V")})
    private void unity$empty(AvatarRenderer<?> self, PoseStack pose, SubmitNodeCollector collector, int light, Identifier skin, boolean sleeve, Operation<Void> original, @Local(argsOnly = true) HumanoidArm arm) {
        var player = UnityClient.mc().player;
        if (UnityClient.ready() && player != null && UnityClient.get().modules.get(RealHands.class).empty(player, arm == HumanoidArm.LEFT, pose, collector, light)) return;
        original.call(self, pose, collector, light, skin, sleeve);
    }

    @WrapOperation(method = "renderArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
    private void unity$turn(ItemInHandRenderer self, LivingEntity holder, ItemStack item, ItemDisplayContext context, PoseStack pose, SubmitNodeCollector collector, int light,
                            Operation<Void> original, @Local(argsOnly = true) InteractionHand hand) {
        if (UnityClient.ready()) {
            int side = context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND ? 1 : -1;
            Showing.turn(pose, hand, side);
            UnityClient.get().modules.get(ViewModel.class).turn(pose, hand, side);
            if (holder instanceof AbstractClientPlayer player) UnityClient.get().modules.get(RealHands.class).hold(player, item, context, pose, collector, light);
        }
        original.call(self, holder, item, context, pose, collector, light);
    }
}
