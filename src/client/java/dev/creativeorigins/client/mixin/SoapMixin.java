package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.creativeorigins.client.Soap;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every face of a soaped item takes the finish, and is drawn see-through even where its texture is solid. */
@Mixin(ItemFeatureRenderer.class)
public class SoapMixin {
	@Inject(method = "getLayerColorSafe([ILnet/minecraft/client/resources/model/geometry/BakedQuad$MaterialInfo;)I",
		at = @At("HEAD"), cancellable = true)
	private static void creativeorigins$soapAll(int[] tints, BakedQuad.MaterialInfo material, CallbackInfoReturnable<Integer> cir) {
		if (Soap.is(tints)) {
			cir.setReturnValue(Soap.TINT);
		}
	}

	@WrapOperation(method = "prepareMainSubmit", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/resources/model/geometry/BakedQuad$MaterialInfo;itemRenderType()Lnet/minecraft/client/renderer/rendertype/RenderType;"))
	private RenderType creativeorigins$seeThrough(BakedQuad.MaterialInfo material, Operation<RenderType> original,
		ItemFeatureRenderer.Submit submit) {
		if (!Soap.is(submit.tintLayers())) {
			return original.call(material);
		}
		return material.sprite().atlasLocation().equals(TextureAtlas.LOCATION_BLOCKS)
			? Sheets.translucentBlockItemSheet() : Sheets.translucentItemSheet();
	}
}
