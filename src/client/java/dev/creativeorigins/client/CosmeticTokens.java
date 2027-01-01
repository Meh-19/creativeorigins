package dev.creativeorigins.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Dynamic;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import org.slf4j.LoggerFactory;

/** Turns a cosmetic token from the catalog into the cosmetic it is redeemed for. */
final class CosmeticTokens {
	private static final String SUFFIX = "_token";
	private static JsonObject models;

	private CosmeticTokens() {
	}

	static boolean isToken(ItemStack stack) {
		return id(stack).endsWith(SUFFIX);
	}

	private static String id(ItemStack stack) {
		return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("creativeorigins_id", "");
	}

	/** The token for a cosmetic, or the cosmetic itself where the catalog has none. */
	static ItemStack token(HolderLookup.Provider registries, ItemStack worn) {
		String name = worn.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompoundOrEmpty("PublicBukkitValues")
			.getStringOr("Cosmetic", "");
		name = name.substring(name.indexOf(':') + 1);
		// A style's own name, such as herald_wings_dimmed, shares the token of the cosmetic it is a style of.
		while (!name.isEmpty()) {
			ItemStack token = Catalog.stack(registries, Catalog.NAMESPACE + ":" + name + SUFFIX);
			if (!token.isEmpty()) {
				return token;
			}
			name = name.substring(0, Math.max(name.lastIndexOf('_'), 0));
		}
		return worn.copy();
	}

	/** Empty if nothing is known about the cosmetic. */
	static ItemStack cosmetic(HolderLookup.Provider registries, ItemStack token) {
		String id = id(token);
		String name = id.substring(id.indexOf(':') + 1, id.length() - SUFFIX.length());
		// Balloons and cosmetics seen in a recording are the real items; the rest are found by their model's name.
		CompoundTag tag = Balloons.ids().get(name);
		if (tag == null) {
			tag = CosmeticLibrary.ids().get(name);
		}
		if (tag != null) {
			ItemStack stack = ItemStack.CODEC.parse(new Dynamic<>(registries.createSerializationContext(NbtOps.INSTANCE), tag))
				.resultOrPartial().orElse(ItemStack.EMPTY);
			return stack.isEmpty() ? stack : stack.copyWithCount(1);
		}
		if (!models().has(name)) {
			return ItemStack.EMPTY;
		}
		JsonArray model = models().getAsJsonArray(name);
		ItemStack stack = switch (model.get(0).getAsString()) {
			case "firework_star" -> Items.FIREWORK_STAR.getDefaultInstance();
			case "stick" -> Items.STICK.getDefaultInstance();
			default -> Items.PAPER.getDefaultInstance();
		};
		stack.set(DataComponents.CUSTOM_MODEL_DATA,
			new CustomModelData(List.of(model.get(1).getAsFloat()), List.of(), List.of(), List.of()));
		var itemName = token.get(DataComponents.ITEM_NAME);
		if (itemName != null) {
			stack.set(DataComponents.ITEM_NAME, itemName);
		}
		return stack;
	}

	private static JsonObject models() {
		if (models == null) {
			models = new JsonObject();
			try (Reader reader = new InputStreamReader(
				CosmeticTokens.class.getResourceAsStream("/assets/creativeorigins/tokens.json"), StandardCharsets.UTF_8)) {
				models = JsonParser.parseReader(reader).getAsJsonObject();
			} catch (IOException e) {
				LoggerFactory.getLogger("creativeorigins").error("Could not load the cosmetic tokens", e);
			}
		}
		return models;
	}
}
