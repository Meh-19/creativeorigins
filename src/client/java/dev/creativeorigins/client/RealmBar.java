package dev.creativeorigins.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Origin Realms titles a boss bar with the realm's name and a role badge. In the pocket world it is rewritten to the name
 * of whoever's creative realm you're in and your role there. The bar's background is drawn from the pack's glyphs, sized to the text, so it is resized
 * to match.
 */
public final class RealmBar {
	/** The pack's badges for this bar, in order: visitor, resident, trusted, owner. */
	private static final String BADGES = "\ua457\ua458\ua459\ua45a";
	private static final char TILE_FIRST = '\ua202';
	private static final char TILE_LAST = '\ua209';
	private static final String JOIN = "\uf801";

	private record Run(String text, Style style) {
	}

	private RealmBar() {
	}

	public static Component rewrite(Component title) {
		if (!Pocket.isActive()) {
			return title;
		}
		List<Run> runs = new ArrayList<>();
		title.visit((style, text) -> {
			runs.add(new Run(text, style));
			return Optional.empty();
		}, Style.EMPTY);
		// A realm can be called anything, so its bar is known by the role badge, and its name is the words before that.
		int badgeAt = 0;
		while (badgeAt < runs.size() && !(runs.get(badgeAt).text().length() == 1 && BADGES.contains(runs.get(badgeAt).text()))) {
			badgeAt++;
		}
		if (badgeAt == runs.size()) {
			return title;
		}
		int end = badgeAt - 1;
		while (end >= 0 && !words(runs.get(end).text())) {
			end--;
		}
		if (end < 0) {
			return title;
		}
		int name = end;
		while (name > 0 && !pictures(runs.get(name - 1).text())) {
			name--;
		}
		String host = Pocket.hostName();
		String badge = String.valueOf(BADGES.charAt(host == null ? 3 : Realm.visitingAs().ordinal()));
		Run old = runs.get(name);
		String mine = (host == null ? Minecraft.getInstance().getUser().getName() : host) + "'s Realm"
			+ (runs.get(end).text().endsWith(" ") ? " " : "");
		float delta = width(mine, old.style()) - width(old.text(), old.style());
		runs.set(name, new Run(mine, old.style()));
		// A name in several colours comes in several pieces.
		for (int i = name + 1; i <= end; i++) {
			delta -= width(runs.get(i).text(), runs.get(i).style());
			runs.set(i, new Run("", runs.get(i).style()));
		}
		Run shown = runs.get(badgeAt);
		delta += width(badge, shown.style()) - width(shown.text(), shown.style());
		runs.set(badgeAt, new Run(badge, shown.style()));
		resizeBackground(runs, name, Math.round(delta));

		MutableComponent result = Component.empty();
		runs.forEach(run -> result.append(Component.literal(run.text()).setStyle(run.style())));
		return result;
	}

	/** The title is: background tiles, a step back over them, then icon, name and badge. */
	private static void resizeBackground(List<Run> runs, int name, int delta) {
		int back = name - 1;
		while (back >= 0 && !isSpacing(runs.get(back).text())) {
			back--;
		}
		// Tiles come in pairs with a one pixel join: an end cap, the middle, an end cap.
		int end = back;
		int start = end;
		while (start >= 2 && runs.get(start - 1).text().equals(JOIN) && isTile(runs.get(start - 2).text())) {
			start -= 2;
		}
		if (back < 0 || end - start < 4 || delta == 0) {
			return;
		}
		Style tileStyle = runs.get(start).style();
		Run join = runs.get(start + 1);
		float joinWidth = width(JOIN, join.style());
		float middle = 0;
		for (int i = start + 2; i < end - 2; i += 2) {
			middle += width(runs.get(i).text(), runs.get(i).style()) + joinWidth;
		}
		float remaining = Math.max(0, middle + delta);
		float built = 0;
		List<Run> tiles = new ArrayList<>();
		for (char tile = TILE_LAST; tile >= TILE_FIRST; tile--) {
			float tileWidth = width(String.valueOf(tile), tileStyle) + joinWidth;
			while (tileWidth > 0 && remaining >= tileWidth) {
				tiles.add(new Run(String.valueOf(tile), tileStyle));
				tiles.add(join);
				remaining -= tileWidth;
				built += tileWidth;
			}
		}
		Run step = runs.get(back);
		int stepBack = Math.round(width(step.text(), step.style()) - (built - middle));
		runs.set(back, new Run(spacing(stepBack, step.style()), step.style()));
		List<Run> old = runs.subList(start + 2, end - 2);
		old.clear();
		old.addAll(tiles);
	}

	/** Whether this is one of the pack's glyphs (a tile, an icon or a space of some width) and not writing. */
	private static boolean pictures(String text) {
		return !text.isEmpty() && text.chars().allMatch(c -> c >= 0xa000 && c <= 0xf8ff);
	}

	private static boolean words(String text) {
		return !text.isBlank() && !pictures(text);
	}

	private static boolean isTile(String text) {
		return text.length() == 1 && text.charAt(0) >= '\ua201' && text.charAt(0) <= TILE_LAST;
	}

	private static boolean isSpacing(String text) {
		return !text.isEmpty() && !text.equals(JOIN) && text.chars().allMatch(c -> c >= 0xf800 && c <= 0xf82f);
	}

	/** A string of the pack's spacing characters that moves by the given number of pixels. */
	private static String spacing(int pixels, Style style) {
		StringBuilder out = new StringBuilder();
		int left = pixels;
		for (int guard = 0; guard < 16 && left != 0; guard++) {
			char best = 0;
			int bestWidth = 0;
			for (char c = '\uf801'; c <= '\uf82f'; c++) {
				int w = Math.round(width(String.valueOf(c), style));
				if (Integer.signum(w) == Integer.signum(left) && Math.abs(w) <= Math.abs(left) && Math.abs(w) > Math.abs(bestWidth)) {
					best = c;
					bestWidth = w;
				}
			}
			if (best == 0) {
				break;
			}
			out.append(best);
			left -= bestWidth;
		}
		return out.toString();
	}

	private static float width(String text, Style style) {
		return Minecraft.getInstance().font.getSplitter().stringWidth(FormattedText.of(text, style));
	}
}
