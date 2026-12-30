package unity.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import unity.UnityClient;
import unity.modules.render.GlassSkin;

/** Glass Skin: armour of glass. Wings and what animals wear stay as they are. */
@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentLayerMixin {
    @WrapOperation(method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;armorCutoutNoCull(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"))
    private RenderType unity$glass(Identifier texture, Operation<RenderType> original, @Local(argsOnly = true) LayerType kind, @Local(argsOnly = true, index = 4) Object state) {
        if (UnityClient.ready() && (kind == LayerType.HUMANOID || kind == LayerType.HUMANOID_LEGGINGS)) {
            Identifier glass = UnityClient.get().modules.get(GlassSkin.class).armor(state, texture);
            if (glass != null) return RenderTypes.entityTranslucent(glass);
        }
        return original.call(texture);
    }
}
