package dev.creativeorigins.client;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;

/** Player heads as the server's menus show them: the pack draws this model with a border. */
final class Heads {
	/** The number the server's menus give a head to ask the pack for the bordered picture. */
	private static final float BORDERED = 14.0F;
	private static final Map<String, ItemStack> unknown = new HashMap<>();

	private Heads() {
	}

	static ItemStack of(String name) {
		var player = Pocket.isActive() ? Pocket.serverPlayer() : Minecraft.getInstance().player;
		var info = player == null ? null : player.connection.getPlayerInfo(name);
		GameProfile profile = info == null ? null : info.getProfile();
		// Someone not online: the game looks their skin up by name, as it does for any head.
		return profile != null ? head(ResolvableProfile.createResolved(profile))
			: unknown.computeIfAbsent(name, n -> head(ResolvableProfile.createUnresolved(n)));
	}

	private static ItemStack head(ResolvableProfile profile) {
		ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
		stack.set(DataComponents.PROFILE, profile);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(BORDERED), List.of(), List.of(), List.of()));
		return stack;
	}
}
