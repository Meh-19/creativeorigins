package dev.creativeorigins.client.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.class)
public interface ItemStackAccessor {
	@Accessor("activeLayerCount")
	int creativeorigins$count();

	@Accessor("layers")
	ItemStackRenderState.LayerRenderState[] creativeorigins$layers();
}
