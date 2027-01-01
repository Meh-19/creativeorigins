package dev.creativeorigins.client;

import com.mojang.serialization.Dynamic;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

/** /cosmetics, in the creative world: what you are wearing. */
final class CosmeticCommands {
	static final String[] SLOTS = {"hat", "backswag", "prop", "balloon"};
	private static final Mannequins.Part[] PARTS = {Mannequins.Part.HAT, Mannequins.Part.BACK, Mannequins.Part.PROP, Mannequins.Part.BALLOON};

	private CosmeticCommands() {
	}

	/** Handles "/cosmetics equip|clear|paint|lead"; anything else is left to the server. */
	static boolean command(String message) {
		String[] words = message.strip().split("\\s+");
		if (words.length < 2 || !words[0].equalsIgnoreCase("/cosmetics")) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return true;
		}
		String argument = words.length > 2 ? words[2].toLowerCase(Locale.ROOT) : null;
		switch (words[1].toLowerCase(Locale.ROOT)) {
			case "equip" -> equip(mc, argument);
			case "clear" -> {
				for (int i = 0; i < SLOTS.length; i++) {
					if (argument == null || argument.equals(SLOTS[i])) {
						Wardrobe.wear(mc, PARTS[i], ItemStack.EMPTY);
					}
				}
				if (argument != null && part(argument) == null) {
					Realm.say(Realm.RED, "Use /cosmetics clear [hat/backswag/prop/balloon]");
				} else {
					Realm.say(Realm.GREEN, argument == null ? "Cosmetics cleared" : "Cleared your " + argument);
				}
			}
			case "paint" -> paint(mc, argument);
			case "lead" -> lead(mc);
			default -> {
				return false;
			}
		}
		return true;
	}

	private static Mannequins.@Nullable Part part(String slot) {
		for (int i = 0; i < SLOTS.length; i++) {
			if (SLOTS[i].equals(slot)) {
				return PARTS[i];
			}
		}
		return null;
	}

	/** Every id /cosmetics equip knows, for Tab. */
	static Set<String> ids() {
		Set<String> ids = new LinkedHashSet<>();
		for (String id : Balloons.ids().keySet()) {
			ids.add(Catalog.NAMESPACE + ":" + id);
		}
		for (String id : CosmeticData.all().keySet()) {
			ids.add(Catalog.NAMESPACE + ":" + id);
		}
		return ids;
	}

	private static void equip(Minecraft mc, @Nullable String id) {
		ItemStack stack;
		if (id == null) {
			ItemStack held = mc.player.getMainHandItem();
			stack = CosmeticTokens.isToken(held) ? CosmeticTokens.cosmetic(mc.level.registryAccess(), held) : held.copyWithCount(1);
		} else {
			String name = id.substring(id.indexOf(':') + 1);
			CompoundTag tag = Balloons.ids().get(name);
			if (tag == null) {
				var entry = CosmeticData.all().get(name);
				tag = entry == null ? CosmeticLibrary.ids().get(name) : entry.item();
			}
			stack = tag == null ? ItemStack.EMPTY
				: ItemStack.CODEC.parse(new Dynamic<>(mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag))
					.resultOrPartial().map(item -> item.copyWithCount(1)).orElse(ItemStack.EMPTY);
		}
		Mannequins.Part part = stack.isEmpty() ? null : CosmeticData.slot(stack);
		if (part == null) {
			Realm.say(Realm.RED, id == null ? "Hold a cosmetic or its token, or use /cosmetics equip originrealms:<id>" : "No cosmetic called " + id);
			return;
		}
		Wardrobe.wear(mc, part, stack);
		if (id == null && CosmeticTokens.isToken(mc.player.getMainHandItem())) {
			Wardrobe.spendToken(mc);
		}
		Realm.say(Realm.GREEN, "Equipped " + stack.getHoverName().getString());
	}

	/** What you have on in a slot, as your own game sees it. */
	static ItemStack worn(Minecraft mc, Mannequins.Part part) {
		if (part == Mannequins.Part.HAT) {
			ItemStack stack = mc.player.getItemBySlot(EquipmentSlot.HEAD);
			return Wardrobe.isWorn(stack) ? stack : ItemStack.EMPTY;
		}
		for (var entity : mc.level.entitiesForRendering()) {
			if (mc.player.getUUID().equals(Wardrobe.owner(entity))) {
				return ((ArmorStand)entity).getItemBySlot(Wardrobe.carried(part));
			}
		}
		return ItemStack.EMPTY;
	}

	private static void paint(Minecraft mc, @Nullable String slot) {
		Mannequins.Part part = slot == null ? null : part(slot);
		if (part == null) {
			Realm.say(Realm.RED, "Use /cosmetics paint <hat/backswag/prop/balloon>");
			return;
		}
		ItemStack stack = worn(mc, part);
		if (stack.isEmpty()) {
			Realm.say(Realm.RED, "You aren't wearing a " + slot);
		} else if (!Cosmetics.isPaintable(stack)) {
			Realm.say(Realm.RED, "Your " + slot + " can't be painted");
		} else {
			// The chat box is still closing; open the table on the next tick.
			mc.schedule(() -> Wardrobe.paint(mc, part));
		}
	}

	/** Turns the balloon lead on or off, for the balloon you have on and every one after it. */
	private static void lead(Minecraft mc) {
		ItemStack stack = worn(mc, Mannequins.Part.BALLOON);
		Boolean set = Wardrobe.lead();
		boolean shown = set != null ? set
			: !stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains(Wardrobe.NO_LEAD);
		Wardrobe.setLead(mc, !shown, stack.copy());
		Realm.say(Realm.GREEN, shown ? "Balloon leads hidden" : "Balloon leads shown");
	}
}
