package dev.creativeorigins.client;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * Origin Realms' painting table, laid out slot for slot from a recording of it: nine colours, seven shades of the one
 * picked, the piece to paint on the left and the painted piece on the right. The screen art is the server pack's.
 */
public final class PaintingTable {
	private static final int INPUT = 19;
	private static final int OUTPUT = 25;
	private static final int HELP = 8;
	private static final int FIRST_SHADE = 46;
	private static final int[] HUE_SLOTS = {12, 13, 14, 21, 22, 23, 30, 31, 32};
	private static final String[] HUES = {"Red", "Orange", "Yellow", "Pink", "White", "Green", "Purple", "Blue", "Light Blue"};
	private static final int[] HUE_COLORS = {0xAB2F2B, 0xFD811C, 0xF7C021, 0xFB8EB0, 0xF7F7F7, 0x5B7816, 0x8643AD, 0x414D9B, 0x3EB8DD};
	private static final int[][] SHADES = {
		{0xCB5148, 0xAC5353, 0xCB3C2A, 0xAB2F2B, 0x971118, 0x883A3F, 0x6D2222},
		{0xFA9B5C, 0xE88438, 0xFD811C, 0xF05E23, 0xA0643E, 0x835432, 0x884B44},
		{0xFFE285, 0xFFC766, 0xF6E051, 0xF7C021, 0xE7A127, 0xF89D25, 0xB87400},
		{0xFFA8DE, 0xFB8EB0, 0xFF668C, 0xCE55B8, 0xB26C9A, 0xD04679, 0xC13349},
		{0xFFFFFF, 0xCCCCCC, 0xB2B2B2, 0x999999, 0x666666, 0x4C4C4C, 0x333333},
		{0x93BA4F, 0x5BB55A, 0x73B319, 0x5B7816, 0x647A4C, 0x4D7A60, 0x425534},
		{0xCB66F9, 0x8643AD, 0xD499FF, 0x9272E4, 0x8D6397, 0x8D4585, 0x5D386B},
		{0x6979E2, 0x3A7CA5, 0x3666A1, 0x5D5D9F, 0x4E617E, 0x414D9B, 0x364D68},
		{0xB0DFE5, 0x81D8D0, 0x3EB8DD, 0x74A4CA, 0x169B9C, 0x23917B, 0x547483},
	};
	// How far along the title the selection frame sits, for chest columns 1 to 7: space to step there, and back again.
	private static final String[] STEP = {
		"\uf802\uf829\uf822", "\uf802\uf82a\uf824", "\uf802\uf82a\uf829\uf826", "\uf802\uf82b\uf828",
		"\uf802\uf82b\uf829\uf828\uf822", "\uf802\uf82b\uf82a\uf828\uf824", "\uf802\uf82b\uf82a\uf829\uf828\uf826"};
	private static final String[] BACK = {
		"\uf80a\uf805", "\uf80a\uf809\uf807", "\uf80a\uf809\uf806\uf809\uf803", "\uf80b\uf808\uf809\uf803",
		"\uf80b\uf809\uf808\uf802\uf809\uf803", "\uf80b\uf80a\uf808\uf804\uf809\uf803", "\uf80b\uf80a\uf809\uf808\uf806\uf809\uf803"};
	private static final String SHADE_FRAME = "\uc30d";

	private PaintingTable() {
	}

	public static void open(ServerPlayer player) {
		player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new Menu(id, inventory), title(-1, -1)));
	}

	/** The table with a worn cosmetic already on it; taking the result puts it back on. */
	static void open(ServerPlayer player, ItemStack worn, java.util.function.Consumer<ItemStack> wear) {
		player.openMenu(new SimpleMenuProvider((id, inventory, who) -> {
			Menu menu = new Menu(id, inventory);
			menu.wear = wear;
			menu.table.setItem(INPUT, worn);
			return menu;
		}, title(-1, -1)));
	}

	private static MutableComponent text(String value, String font) {
		MutableComponent component = Component.literal(value);
		return font == null ? component
			: component.setStyle(Style.EMPTY.withFont(new FontDescription.Resource(Identifier.parse(font))));
	}

	private static Component title(int hue, int shade) {
		MutableComponent title = Component.empty().withColor(0xFFFFFF)
			.append(text("\ueff3", "minecraft:space"))
			.append(text("\ue005", "minecraft:menus/player_inventory"))
			.append(text("\ueff7\ueff5\ueff3\ueff0", "minecraft:space"))
			.append(text("\uf808\uc108\uf80b\uf80a\uf809\uf808\uf801\uf80a\uf809", null));
		if (hue >= 0) {
			// The three rows of colours each have their own frame glyph; they span chest columns 3 to 5.
			title.append(text(STEP[2 + hue % 3] + (char)(0xC309 + hue / 3) + BACK[2 + hue % 3], null));
		}
		if (shade >= 0) {
			title.append(text(STEP[shade] + SHADE_FRAME + BACK[shade], null));
		}
		return title;
	}

	private static ItemStack button(net.minecraft.world.item.Item item, int model, String name, Integer color) {
		ItemStack stack = item.getDefaultInstance();
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float)model), List.of(), List.of(), List.of()));
		stack.set(DataComponents.ITEM_NAME, Component.literal(name));
		if (color != null) {
			stack.set(DataComponents.FIREWORK_EXPLOSION, new FireworkExplosion(FireworkExplosion.Shape.SMALL_BALL,
				it.unimi.dsi.fastutil.ints.IntList.of(color), it.unimi.dsi.fastutil.ints.IntList.of(), false, false));
			stack.set(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT.withHidden(DataComponents.FIREWORK_EXPLOSION, true));
		}
		return stack;
	}

	private static final class Menu extends ChestMenu {
		private final SimpleContainer table;
		private int hue = -1;
		private int shade = -1;
		/** Set when the piece on the table is one you are wearing. */
		private java.util.function.Consumer<ItemStack> wear;

		Menu(int id, Inventory inventory) {
			this(id, inventory, new SimpleContainer(54));
		}

		private Menu(int id, Inventory inventory, SimpleContainer table) {
			super(MenuType.GENERIC_9x6, id, inventory, table, 6);
			this.table = table;
			table.setItem(HELP, button(Items.PAPER, 8006, "Learn more about Painting", null));
			for (int i = 0; i < HUE_SLOTS.length; i++) {
				table.setItem(HUE_SLOTS[i], button(Items.FIREWORK_STAR, 8005, HUES[i], HUE_COLORS[i]));
			}
		}

		private void refresh() {
			for (int i = 0; i < 7; i++) {
				this.table.setItem(FIRST_SHADE + i,
					this.hue < 0 ? ItemStack.EMPTY : button(Items.FIREWORK_STAR, 8005, "Select Shade", SHADES[this.hue][i]));
			}
			ItemStack input = this.table.getItem(INPUT);
			boolean ready = this.shade >= 0 && !input.isEmpty() && (Cosmetics.isPaintbrush(input) || Cosmetics.isPaintable(input));
			this.table.setItem(OUTPUT, ready ? Cosmetics.painted(input, SHADES[this.hue][this.shade]) : ItemStack.EMPTY);
		}

		@Override
		public void clicked(int slot, int button, ContainerInput input, Player player) {
			if (slot >= 0 && slot < 54 && slot != INPUT) {
				this.press(slot, input, player);
			} else if (this.wear == null) {
				super.clicked(slot, button, input, player);
			}
			this.refresh();
			this.sendAllDataToRemote();
		}

		private void press(int slot, ContainerInput input, Player player) {
			if (input != ContainerInput.PICKUP && input != ContainerInput.QUICK_MOVE) {
				return;
			}
			for (int i = 0; i < HUE_SLOTS.length; i++) {
				if (HUE_SLOTS[i] == slot) {
					this.hue = i;
					this.shade = 0;
					click(player);
					this.changed(player);
					return;
				}
			}
			if (this.hue >= 0 && slot >= FIRST_SHADE && slot < FIRST_SHADE + 7) {
				this.shade = slot - FIRST_SHADE;
				click(player);
				this.changed(player);
			} else if (slot == OUTPUT && !this.table.getItem(OUTPUT).isEmpty() && this.wear != null) {
				this.wear.accept(this.table.getItem(OUTPUT).copy());
				player.level().playSound(null, player.blockPosition(), SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
				((ServerPlayer)player).closeContainer();
			} else if (slot == OUTPUT && !this.table.getItem(OUTPUT).isEmpty()) {
				ItemStack painted = this.table.getItem(OUTPUT).copy();
				if (input == ContainerInput.QUICK_MOVE) {
					if (!player.getInventory().add(painted)) {
						return;
					}
				} else if (this.getCarried().isEmpty()) {
					this.setCarried(painted);
				} else {
					return;
				}
				this.table.setItem(INPUT, ItemStack.EMPTY);
				player.level().playSound(null, player.blockPosition(), SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
			}
		}

		private static void click(Player player) {
			if (player instanceof ServerPlayer server) {
				server.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(SoundEvents.UI_BUTTON_CLICK,
					SoundSource.MASTER, server.getX(), server.getY(), server.getZ(), 0.4F, 1.0F, 0));
			}
		}

		/** The selection frames are part of the title, so picking a colour sends the screen again. */
		private void changed(Player player) {
			if (player instanceof ServerPlayer server) {
				server.connection.send(new ClientboundOpenScreenPacket(this.containerId, this.getType(), title(this.hue, this.shade)));
			}
		}

		@Override
		public ItemStack quickMoveStack(Player player, int index) {
			if (this.wear != null) {
				return ItemStack.EMPTY;
			}
			Slot slot = this.slots.get(index);
			if (!slot.hasItem()) {
				return ItemStack.EMPTY;
			}
			ItemStack stack = slot.getItem();
			if (index == INPUT) {
				this.moveItemStackTo(stack, 54, this.slots.size(), true);
			} else if (index >= 54) {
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
		public void removed(Player player) {
			ItemStack left = this.table.removeItemNoUpdate(INPUT);
			super.removed(player);
			if (!left.isEmpty() && this.wear == null) {
				// A creative inventory with no room left can lose it; it is one click to get another.
				player.getInventory().add(left);
			}
		}
	}
}
