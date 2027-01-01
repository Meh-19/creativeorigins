package dev.creativeorigins.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/**
 * /creative realms: your saved realms and those you're a member of, on the server pack's realm list page with the
 * featured row given over to the list. Positions are measured on the 256 square pictures.
 */
final class RealmsScreen extends Screen {
	private static final String MENUS = "textures/custom_ui/menus/";
	private static final String PAGE = "navigator/public_realms/";
	private static final int[] ROWS = {60, 78, 96, 114};
	private static final int PER_PAGE = 9 * ROWS.length;
	private static final String[] FILTERS = {"All", "Yours", "Added to"};
	private static final String[] FILTER_PICTURES = {"shared/filter_all", PAGE + "filter_player", PAGE + "filter_added_to"};
	private static final String[] SORTS = {"Most players", "Fewest players", "Alphabetical"};
	private static final String[] SORT_PICTURES = {PAGE + "sort_count_desc", PAGE + "sort_count_asc", "shared/sort_alpha_asc"};

	private static final Identifier PIN = Identifier.withDefaultNamespace("textures/custom/ui/slot_overlays.png");

	private static int filter;
	private static int sort;
	private int page;
	private @Nullable Entry hovered;

	/** One realm in the list: a folder of yours, or another player's. */
	private record Entry(String key, String title, String owner, boolean mine, int players) {
	}

	RealmsScreen() {
		super(Component.literal("Creative Realms"));
		Saves.prepare();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static boolean home() {
		return Pocket.isActive() && !Pocket.isVisiting();
	}

	private List<Entry> entries() {
		String me = Minecraft.getInstance().getUser().getName();
		List<Entry> entries = new ArrayList<>();
		if (filter != 2) {
			for (String name : Saves.list()) {
				int players = home() && name.equals(Pocket.worldId()) ? Realm.present().size() : 0;
				entries.add(new Entry("save:" + name, name, me, true, players));
			}
		}
		if (filter != 1) {
			for (String host : Realm.joined()) {
				entries.add(new Entry("player:" + host, host + "'s Realm", host, false, host.equals(Pocket.hostName()) ? Realm.present().size() : 0));
			}
		}
		Comparator<Entry> order = Comparator.comparing(Entry::title, String.CASE_INSENSITIVE_ORDER);
		if (sort < 2) {
			Comparator<Entry> count = Comparator.comparingInt(Entry::players);
			order = (sort == 0 ? count.reversed() : count).thenComparing(order);
		}
		// Pinned ones come first, whatever the order.
		entries.sort(Comparator.<Entry, Boolean>comparing(entry -> !Realm.pinned(entry.key())).thenComparing(order));
		return entries;
	}

	private int originX() {
		return this.width / 2 - 88;
	}

	private int originY() {
		return this.height / 2 - 92;
	}

	private boolean over(double mouseX, double mouseY, int x0, int y0, int x1, int y1) {
		double x = mouseX - originX();
		double y = mouseY - originY();
		return x >= x0 && x < x1 && y >= y0 && y < y1;
	}

	private static Identifier texture(String name) {
		return Identifier.withDefaultNamespace(MENUS + name + ".png");
	}

	private void picture(GuiGraphicsExtractor graphics, String name) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture(name), originX(), originY(), 0.0F, 0.0F, 256, 256, 256, 256);
	}

	/** Draws part of the page's background somewhere on it, stretched to the size given. */
	private void part(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int u, int v, int uWidth, int vHeight) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture(PAGE + "background"), originX() + x, originY() + y, u, v, width, height,
			uWidth, vHeight, 256, 256);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		List<Entry> entries = entries();
		this.page = Math.max(0, Math.min(this.page, (entries.size() - 1) / PER_PAGE));
		picture(graphics, PAGE + "background");
		picture(graphics, home() ? PAGE + "own_realm_unavailable" : PAGE + "own_realm");
		picture(graphics, FILTER_PICTURES[filter]);
		picture(graphics, SORT_PICTURES[sort]);
		// Paint over the two old headings and the featured row, then lay the rows of slots out afresh.
		part(graphics, 30, 20, 100, 18, 30, 20, 1, 18);
		part(graphics, 2, 41, 172, 1, 2, 80, 172, 1);
		part(graphics, 2, 42, 172, 104, 2, 134, 172, 1);
		graphics.centeredText(this.font, "Creative Realms", originX() + 88, originY() + 25, 0xFFFFFFFF);
		graphics.text(this.font, "Creative Realms", originX() + 9, originY() + 47, 0xFF404040, false);
		for (int i = 0; i < PER_PAGE; i++) {
			part(graphics, 8 + 18 * (i % 9), ROWS[i / 9], 16, 16, 8, 96, 16, 16);
		}
		this.hovered = null;
		for (int i = 0; i < PER_PAGE && this.page * PER_PAGE + i < entries.size(); i++) {
			Entry entry = entries.get(this.page * PER_PAGE + i);
			int x = 8 + 18 * (i % 9);
			int y = ROWS[i / 9];
			graphics.item(Heads.of(entry.owner()), originX() + x, originY() + y);
			if (Realm.pinned(entry.key())) {
				// The server's pin, cut from its overlay sheet; its own head model would put it in the middle.
				graphics.nextStratum();
				graphics.blit(RenderPipelines.GUI_TEXTURED, PIN, originX() + x + 11, originY() + y, 24.0F, 0.0F, 5, 6, 128, 8);
			}
			if (over(mouseX, mouseY, x, y, x + 16, y + 16)) {
				this.hovered = entry;
			}
		}
		String pages = (this.page + 1) + "/" + (Math.max(0, entries.size() - 1) / PER_PAGE + 1);
		graphics.centeredText(this.font, pages, originX() + 70, originY() + 150, 0xFFC6C6C6);
		List<Component> tooltip = this.hovered != null ? describe(this.hovered) : hint(mouseX, mouseY);
		if (tooltip != null) {
			graphics.setComponentTooltipForNextFrame(this.font, tooltip, mouseX, mouseY);
		}
	}

	private static Component line(String text, int colour) {
		return Component.literal(text).withColor(colour);
	}

	private List<Component> describe(Entry entry) {
		boolean here = entry.mine() ? home() && entry.title().equals(Pocket.worldId()) : entry.owner().equals(Pocket.hostName());
		List<Component> lines = new ArrayList<>();
		lines.add(line(entry.title(), 0xFFFFFF));
		lines.add(line("Owner: " + entry.owner(), 0xA7AEBA));
		if (here) {
			lines.add(line("Players: " + entry.players(), 0xA7AEBA));
			lines.add(line("You're here", Realm.GREEN));
		} else if (!entry.mine()) {
			lines.add(Realm.onServer(entry.owner()) ? line("Owner online", Realm.GREEN) : line("Owner offline", Realm.RED));
			lines.add(line("Role: Member", 0xA7AEBA));
		}
		lines.add(Component.empty());
		var options = this.minecraft.options;
		lines.add(line("- " + options.keyAttack.getTranslatedKeyMessage().getString() + " to Visit", 0x9FC5F0));
		lines.add(line("- " + options.keyUse.getTranslatedKeyMessage().getString() + " to " + (Realm.pinned(entry.key()) ? "Unpin" : "Pin"), 0x9FC5F0));
		return lines;
	}

	private @Nullable List<Component> hint(double x, double y) {
		if (over(x, y, 8, 20, 24, 36)) {
			return List.of(line("Close", 0xFFFFFF));
		}
		if (over(x, y, 134, 20, 150, 36)) {
			return List.of(line("Learn more about Creative Realms", 0xFFFFFF));
		}
		if (over(x, y, 152, 20, 168, 36)) {
			return List.of(line(home() ? "You're in your realm" : "Teleport to Your Realm", 0xFFFFFF));
		}
		if (over(x, y, 8, 146, 41, 161)) {
			return List.of(line("Previous page", 0xFFFFFF));
		}
		if (over(x, y, 99, 146, 132, 161)) {
			return List.of(line("Next page", 0xFFFFFF));
		}
		if (over(x, y, 134, 146, 150, 161)) {
			return choices("Filter by", FILTERS, filter);
		}
		if (over(x, y, 152, 146, 168, 161)) {
			return choices("Sort by", SORTS, sort);
		}
		return null;
	}

	private static List<Component> choices(String title, String[] options, int chosen) {
		List<Component> lines = new ArrayList<>();
		lines.add(line(title, 0xFFFFFF));
		for (int i = 0; i < options.length; i++) {
			lines.add(line("\u2022 " + options[i], i == chosen ? Realm.GREEN : 0xA7AEBA));
		}
		return lines;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		double x = event.x();
		double y = event.y();
		if (over(x, y, 8, 20, 24, 36)) {
			click();
			onClose();
		} else if (over(x, y, 134, 20, 150, 36)) {
			click();
			onClose();
			Realm.say(Realm.ORANGE, "Every world folder in creative_saves is one of your realms. Drop downloaded or your own worlds in there. "
				+ "Attack on a realm to go to it (your visitors come too), use to pin it.");
			Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal("[OPEN FOLDER]").withStyle(style -> style
				.withColor(Realm.GREEN).withClickEvent(new ClickEvent.OpenFile(Saves.folder().toString()))));
		} else if (over(x, y, 152, 20, 168, 36)) {
			if (!home()) {
				click();
				onClose();
				Realm.command("/creative realm tp");
			}
		} else if (over(x, y, 8, 146, 41, 161)) {
			click();
			this.page--;
		} else if (over(x, y, 99, 146, 132, 161)) {
			click();
			this.page++;
		} else if (over(x, y, 134, 146, 150, 161)) {
			click();
			filter = (filter + 1) % FILTERS.length;
			this.page = 0;
		} else if (over(x, y, 152, 146, 168, 161)) {
			click();
			sort = (sort + 1) % SORTS.length;
			this.page = 0;
		} else {
			List<Entry> entries = entries();
			for (int i = 0; i < PER_PAGE && this.page * PER_PAGE + i < entries.size(); i++) {
				int left = 8 + 18 * (i % 9);
				int top = ROWS[i / 9];
				if (over(x, y, left, top, left + 16, top + 16)) {
					// Your own controls: attack is the "left click" and use the "right click", whatever they are bound to.
					var options = this.minecraft.options;
					boolean pin = options.keyUse.matchesMouse(event);
					if (pin || options.keyAttack.matchesMouse(event)) {
						click();
						choose(entries.get(this.page * PER_PAGE + i), pin);
					}
					return true;
				}
			}
			return super.mouseClicked(event, doubled);
		}
		return true;
	}

	/** The same two controls bound to keys work on whatever the mouse is over. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		var options = this.minecraft.options;
		boolean pin = options.keyUse.matches(event);
		if (this.hovered != null && (pin || options.keyAttack.matches(event))) {
			click();
			choose(this.hovered, pin);
			return true;
		}
		return super.keyPressed(event);
	}

	private void choose(Entry entry, boolean pin) {
		if (pin) {
			Realm.togglePin(entry.key());
		} else if (entry.mine()) {
			onClose();
			Realm.goTo(entry.title());
		} else if (!Realm.onServer(entry.owner())) {
			onClose();
			Realm.say(Realm.RED, entry.owner() + " is offline, you cannot visit their creative realm!");
		} else {
			onClose();
			Realm.command("/creative realm tp " + entry.owner());
		}
	}

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}
}
