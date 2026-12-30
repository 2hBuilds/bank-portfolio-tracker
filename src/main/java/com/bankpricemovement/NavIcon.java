package com.bankpricemovement;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import net.runelite.client.ui.ColorScheme;

/**
 * The sidebar button's icon (contract C34; one of {@link SidebarIcon}'s six since 1.4.0), 16 x 16 px - the size the sidebar draws navigation icons at: the
 * 2hBuilds coin in the top-left corner and this plugin's four {@link ColorScheme#BRAND_ORANGE} bars rising to the
 * right along the bottom, on transparent. The coin is the family mark every 2hBuilds plugin carries, the same as
 * Why Lag's: a hammered gold disc 9 px across with its "2h" struck in dark brown, drawn by {@link CoinGlyph}, the
 * one picture every 2hBuilds plugin copies. The two never touch - the coin sits on the clear ground above the short
 * bars, so its letters stay readable at true size. Drawn in code, like Loot and Beam's {@code TabIcons}, so it needs
 * no image-loading helper. (The only image files the plugin ships are the brands' own marks beside the settings
 * icon, {@link SupportLinks#markIcon}, since 1.0.9.)
 *
 * <p>{@code NavigationButton.builder().icon(...)} takes a {@link BufferedImage}
 * ({@code runelite-client/src/main/java/net/runelite/client/ui/NavigationButton.java:47}), which is what this
 * returns; a fresh image per call, so a plugin restart never shares a bitmap with a button already removed.
 */
public final class NavIcon {
	/** The sidebar icon size; MaterialTab and every bundled panel button use 16 px. */
	public static final int SIZE = 16;

	/** The bars: left edge and height of each, all 3 px wide with a 1 px gap, standing on the bottom row. */
	private static final int[] BAR_X = {1, 5, 9, 13};
	private static final int[] BAR_HEIGHT = {2, 4, 6, 9};
	private static final int BAR_WIDTH = 3;
	/** The coin stacks (1.4.0) stand where the bars do; a coin is two rows, its edge and its lit face. */
	private static final int[] STACK_HEIGHT = {4, 6, 8, 14};
	private static final Color COIN_LIGHT = new Color(240, 200, 90);
	private static final Color COIN_SHADE = new Color(196, 156, 58);
	private static final Color COIN_EDGE = new Color(140, 102, 30);
	/** The moneybag (1.4.0), from column 5, row 2: t its cloth, s the shade, k the tie, g the green dollar sign. */
	private static final String[] BAG = {
		"    t t    ",
		"    ttt    ",
		"    kkk    ",
		"   ttttt   ",
		"  ttttttts ",
		" ttttgtttss",
		"ttttggggtts",
		"tttgtgtttts",
		"ttttgggttts",
		"tttttgtgtts",
		"tttggggttss",
		"tttttgttsss",
		"sttttttssss",
		" sssssssss ",
	};
	/** The bag without the coin: drawn anew to fill the whole icon (the user, 2026-12-30). */
	private static final String[] BIG_BAG = {
		"    tt tt tt    ",
		"    tttttttt    ",
		"     kkkkkk     ",
		"    ttttttts    ",
		"  ttttttttttts  ",
		" ttttttttttttss ",
		" ttttttggttttss ",
		"ttttttgggggtttss",
		"tttttggtttttttss",
		"ttttttggggttttss",
		"tttttttttggttsss",
		"tttttgggggtttsss",
		"tttttttggtttssss",
		"ttttttttttssssss",
		" sstttttsssssss ",
		"  ssssssssssss  ",
	};
	private static final Color CLOTH = new Color(214, 180, 120);
	private static final Color CLOTH_SHADE = new Color(168, 130, 78);
	private static final Color TIE = new Color(110, 76, 40);
	private static final Color DOLLAR = new Color(20, 140, 44);

	private NavIcon() {
	}

	/** A new 16 x 16 ARGB image of {@code icon}. */
	static BufferedImage create(SidebarIcon icon) {
		BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		try {
			if (icon == SidebarIcon.MONEYBAG) {
				paintBag(img, BIG_BAG, 0, 0);
			} else if (icon == SidebarIcon.MONEYBAG_COIN) {
				paintBag(img, BAG, 5, 2);
			} else if (icon == SidebarIcon.STACKS || icon == SidebarIcon.STACKS_COIN) {
				paintStacks(g);
			} else {
				// Four bars, each taller than the last, standing on the bottom edge.
				g.setColor(ColorScheme.BRAND_ORANGE);
				for (int i = 0; i < BAR_X.length; i++) {
					g.fillRect(BAR_X[i], SIZE - BAR_HEIGHT[i], BAR_WIDTH, BAR_HEIGHT[i]);
				}
			}

			// The coin: the family mark, drawn by CoinGlyph (antialiased discs, then the letters crisp on top).
			if (icon.coin) { CoinGlyph.paint(g); }
		} finally {
			g.dispose();
		}
		return img;
	}

	private static void paintStacks(Graphics2D g) {
		for (int i = 0; i < BAR_X.length; i++) {
			for (int up = 1; up <= STACK_HEIGHT[i]; up++) {
				boolean edge = up % 2 == 1;
				g.setColor(edge ? COIN_EDGE : COIN_LIGHT);
				g.fillRect(BAR_X[i], SIZE - up, BAR_WIDTH, 1);
				if (!edge) {
					g.setColor(COIN_SHADE);
					g.fillRect(BAR_X[i] + BAR_WIDTH - 1, SIZE - up, 1, 1);
				}
			}
		}
	}

	private static void paintBag(BufferedImage img, String[] bag, int left, int top) {
		for (int y = 0; y < bag.length; y++) {
			for (int x = 0; x < bag[y].length(); x++) {
				char c = bag[y].charAt(x);
				if (c == ' ') { continue; }
				img.setRGB(left + x, top + y, (c == 't' ? CLOTH : c == 's' ? CLOTH_SHADE : c == 'k' ? TIE : DOLLAR).getRGB());
			}
		}
	}
}
