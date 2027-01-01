package dev.creativeorigins.client.mixin;

import dev.creativeorigins.client.SharedContent;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.Map;
import net.fabricmc.fabric.impl.registry.sync.RegistrySyncManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Fabric tells each joining player what content to expect; a visitor is told only about what they have. */
@Mixin(value = RegistrySyncManager.class, remap = false)
public class RegistryShareMixin {
	@Redirect(method = "configureClient", remap = false, require = 0, at = @At(value = "INVOKE",
			target = "Lnet/fabricmc/fabric/impl/registry/sync/RegistrySyncManager;createAndPopulateRegistryMap()Ljava/util/Map;"))
	private static Map<Identifier, Object2IntMap<Identifier>> creativeorigins$share(
			ServerConfigurationPacketListenerImpl player, MinecraftServer server) {
		return SharedContent.forPlayer(player, RegistrySyncManager.createAndPopulateRegistryMap());
	}
}
