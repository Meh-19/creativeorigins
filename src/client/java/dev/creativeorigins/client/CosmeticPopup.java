package dev.creativeorigins.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** The box Origin Realms shows while you aim at a part of a mannequin, using the icons from its resource pack. */
final class CosmeticPopup {
	private static final FontDescription KEYS = new FontDescription.Resource(Identifier.withDefaultNamespace("tooltips/keybind"));
	private static final int TEXT = 0x9FC5F0;
	private static final int VERB = 0x0099DB;

	private CosmeticPopup() {
	}

	static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() != null) {
			return;
		}
		Mannequins.Aim aim = Mannequins.lookingAt(mc);
		if (aim == null) {
			return;
		}
		ItemStack item = aim.mannequin().item(aim.part());
		List<Component> lines = new ArrayList<>();
		if (item.isEmpty()) {
			lines.add(Component.literal(aim.part().title));
			lines.add(Component.literal("Empty").withColor(0xAAAAAA));
			lines.add(Component.empty());
			lines.add(hint("\ue101", "Right-Click to ", "Place"));
		} else {
			lines.add(item.getHoverName());
			lines.add(Component.literal(aim.part().title).withColor(0xAAAAAA));
			String style = CosmeticData.style(item);
			if (style != null) {
				lines.add(Component.literal(style).withColor(0xAAAAAA));
			}
			Cosmetics.lore(item).stream().filter(line -> line.getString().contains(Cosmetics.PAINTABLE_BADGE)).forEach(lines::add);
			lines.add(Component.empty());
			if (Cosmetics.isPaintbrush(mc.player.getMainHandItem())) {
				lines.add(hint("\ue100", "Left-Click to ", "Copy Color"));
				lines.add(hint("\ue101", "Right-Click to ", "Paint"));
			} else {
				lines.add(hint("\ue100", "Left-Click to ", "Remove"));
				if (!mc.player.getMainHandItem().isEmpty()) {
					lines.add(hint("\ue101", "Right-Click to ", "Replace"));
				} else if (CosmeticData.hasStyles(item)) {
					lines.add(hint("\ue101", "Right-Click to ", "Change"));
				} else if (aim.part() == Mannequins.Part.BALLOON) {
					lines.add(hint("\ue101", "Right-Click to ", "Rotate"));
				}
			}
		}
		Component notice = Mannequins.notice();
		if (notice != null) {
			lines.add(notice.copy().withColor(0xFF8888));
		}
		int width = lines.stream().mapToInt(mc.font::width).max().orElse(0);
		graphics.tooltip(mc.font, lines.stream().map(line -> ClientTooltipComponent.create(line.getVisualOrderText())).toList(),
			(graphics.guiWidth() - width) / 2 - 12, graphics.guiHeight() / 2 + 32, DefaultTooltipPositioner.INSTANCE, null, false);
	}

	private static MutableComponent hint(String icon, String text, String verb) {
		return Component.empty()
			.append(Component.literal(icon).withStyle(style -> style.withFont(KEYS).withColor(0xFFFFFF)))
			.append(Component.literal(" - " + text).withColor(TEXT))
			.append(Component.literal(verb).withColor(VERB));
	}
}
