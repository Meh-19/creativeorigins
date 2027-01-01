package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.creativeorigins.client.Soap;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A soaped item is drawn with the see-through things, all of it. */
@Mixin(SubmitNodeCollection.class)
public class SoapSubmitMixin {
	@WrapOperation(method = "submitItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/model/geometry/ItemQuads;translucent()Ljava/util/List;"))
	private List<?> creativeorigins$translucent(ItemQuads quads, Operation<List<?>> original, @Local(argsOnly = true) int[] tints) {
		return Soap.is(tints) ? quads.all() : original.call(quads);
	}

	@WrapOperation(method = "submitItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/model/geometry/ItemQuads;solid()Ljava/util/List;"))
	private List<?> creativeorigins$solid(ItemQuads quads, Operation<List<?>> original, @Local(argsOnly = true) int[] tints) {
		return Soap.is(tints) ? List.of() : original.call(quads);
	}
}
