package dev.creativeorigins.client;

import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Origin Realms' salvaging table, laid out from a recording of it: a tool goes in on the left, and the relic it was
 * forged with and the skin it wears are offered on the right. Taking one takes it off the tool.
 */
public final class SalvagingTable {
	private static final int INPUT = 11;
	private static final int RELIC = 6;
	private static final int SKIN = 24;
	private static final int SIZE = 27;
	/** Gear forged from platinum with a relic, and the catalog name of the relic. The shadow rib is wraith_ribs. */
	private static final Map<String, String> RELICS = Map.of(
		"spirit", "marauder_horn", "shadow", "wraith_ribs", "toxic", "toxic_spores");

	private SalvagingTable() {
	}

	public static void open(ServerPlayer player) {
		player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new Menu(id, inventory), title()));
	}

	private static MutableComponent text(String value, String font) {
		return Component.literal(value).setStyle(Style.EMPTY.withFont(new FontDescription.Resource(Identifier.parse(font))));
	}

	private static Component title() {
		return Component.empty().withColor(0xFFFFFF)
			.append(text("\uEFF3", "minecraft:space"))
			.append(text("\uE002", "minecraft:menus/player_inventory"))
			.append(text("\uEFF7\uEFF5\uEFF3\uEFF0", "minecraft:space"))
			.append(text("\uFFD0\uE000\uE001", "minecraft:menus/salvaging/home"));
	}

	/** "spirit" for a spirit tool and so on, or empty. */
	private static String gear(ItemStack tool) {
		String id = ItemTags.id(tool);
		int split = id.indexOf('_');
		return split < 0 || !RELICS.containsKey(id.substring(0, split)) || !Skins.isTool(tool) ? "" : id.substring(0, split);
	}

	private static ItemStack item(Player player, String id) {
		return Catalog.stack(player.registryAccess(), Catalog.NAMESPACE + ":" + id);
	}

	/** The platinum tool this one was forged from, keeping its name, enchantments and skin. */
	private static ItemStack platinum(Player player, ItemStack tool) {
		ItemStack result = item(player, "platinum" + ItemTags.id(tool).substring(gear(tool).length()));
		if (result.isEmpty()) {
			return result;
		}
		ItemStack bare = Skins.stripped(tool);
		result.set(DataComponents.LORE, bare.get(DataComponents.LORE));
		result.set(DataComponents.CUSTOM_NAME, bare.get(DataComponents.CUSTOM_NAME));
		result.set(DataComponents.ENCHANTMENTS, bare.get(DataComponents.ENCHANTMENTS));
		result.set(DataComponents.DAMAGE, bare.get(DataComponents.DAMAGE));
		String worn = Skins.worn(tool);
		if (worn != null) {
			ItemStack skinned = Skins.apply(result, item(player, worn), player.registryAccess());
			if (!skinned.isEmpty()) {
				return skinned;
			}
		}
		return result;
	}

	private static final class Menu extends ChestMenu {
		private final SimpleContainer table;
		private final Player player;

		Menu(int id, Inventory inventory) {
			this(id, inventory, new SimpleContainer(SIZE));
		}

		private Menu(int id, Inventory inventory, SimpleContainer table) {
			super(MenuType.GENERIC_9x3, id, inventory, table, 3);
			this.table = table;
			this.player = inventory.player;
		}

		private void refresh() {
			ItemStack tool = this.table.getItem(INPUT);
			String gear = gear(tool);
			String worn = tool.isEmpty() ? null : Skins.worn(tool);
			this.table.setItem(RELIC, gear.isEmpty() ? ItemStack.EMPTY : item(this.player, RELICS.get(gear)));
			this.table.setItem(SKIN, worn == null ? ItemStack.EMPTY : item(this.player, worn));
		}

		@Override
		public void clicked(int slot, int button, ContainerInput input, Player who) {
			if (slot >= 0 && slot < SIZE && slot != INPUT) {
				if (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE) {
					this.salvage(slot);
				}
			} else {
				super.clicked(slot, button, input, who);
			}
			this.refresh();
			this.sendAllDataToRemote();
		}

		private void salvage(int slot) {
			ItemStack offered = this.table.getItem(slot);
			if (slot != RELIC && slot != SKIN || offered.isEmpty()) {
				return;
			}
			ItemStack tool = this.table.getItem(INPUT);
			ItemStack left = slot == SKIN ? Skins.stripped(tool) : platinum(this.player, tool);
			// Nothing is taken off unless there is somewhere to put it.
			if (left.isEmpty() || !this.player.getInventory().add(offered.copy())) {
				return;
			}
			this.table.setItem(INPUT, left);
			this.player.level().playSound(null, this.player.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.0F, 0.5F);
		}

		@Override
		public ItemStack quickMoveStack(Player who, int index) {
			Slot slot = this.slots.get(index);
			if (!slot.hasItem()) {
				return ItemStack.EMPTY;
			}
			ItemStack stack = slot.getItem();
			if (index == INPUT) {
				this.moveItemStackTo(stack, SIZE, this.slots.size(), true);
			} else if (index >= SIZE && Skins.isTool(stack)) {
				this.moveItemStackTo(stack, INPUT, INPUT + 1, false);
			}
			if (stack.isEmpty()) {
				slot.setByPlayer(ItemStack.EMPTY);
			} else {
				slot.setChanged();
			}
			return ItemStack.EMPTY;
		}

		@Override
		public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
			return target.container != this.table;
		}

		@Override
		public boolean canDragTo(Slot slot) {
			return slot.container != this.table;
		}

		@Override
		public void removed(Player who) {
			ItemStack left = this.table.removeItemNoUpdate(INPUT);
			super.removed(who);
			if (!left.isEmpty()) {
				who.getInventory().add(left);
			}
		}
	}
}
