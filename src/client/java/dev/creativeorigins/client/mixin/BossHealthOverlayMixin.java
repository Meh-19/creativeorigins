package dev.creativeorigins.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.creativeorigins.client.RealmBar;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BossHealthOverlay.class)
public class BossHealthOverlayMixin {
	@ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/LerpingBossEvent;getName()Lnet/minecraft/network/chat/Component;"))
	private Component creativeorigins$myRealm(Component name) {
		return RealmBar.rewrite(name);
	}
}
