package com.bankpricemovement;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.border.EmptyBorder;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * A row's "Get reference price from" (release 1.4.0): High alch, then what the item can be made into, dearest first, the
 * one in use ticked. The lines are built when the side list is opened, from the status of that moment.
 */
final class ReferenceMenu extends JMenu {
	static final String TEXT = "Get reference price from";
	static final String HEADER = "Reference price";
	static final String HIGH_ALCH = "High alch";

	private static final Font WORDS = Widgets.sans(12);
	private static final Font SMALL = Widgets.sans(11);
	private static final int LINE = 22;
	private static final int PICTURE = 19;
	private static final int PICTURE_X = 19;
	private static final int WORDS_X = 45;
	private static final int LEAST_WIDTH = 248;

	private final MovementRow row;
	private final Supplier<PriceService.Status> status;
	private final boolean hide;
	private final ItemManager itemManager;
	/** Told the product picked, 0 for High alch. */
	private final IntConsumer pick;
	private int width;
	private int gpWidth;

	ReferenceMenu(MovementRow row, Supplier<PriceService.Status> status, boolean hide, ItemManager itemManager,
		IntConsumer pick) {
		super(TEXT);
		this.row = row;
		this.status = status;
		this.hide = hide;
		this.itemManager = itemManager;
		this.pick = pick;
		setFont(WORDS);
		getPopupMenu().setBorder(new EmptyBorder(5, 5, 5, 5));
	}

	/** Whether the row's menu has this entry now: a listed item, at alch or a picked price, with a player logged in. */
	boolean offered() {
		PriceService.Status now = status.get();
		return now != null && now.loggedIn() && now.references().containsKey(row.id())
			&& (row.source() == MovementRow.PriceSource.ALCH || ReferencePrices.shipped().picked(row) != null);
	}

	/** Builds the header and the lines. */
	void fill() {
		removeAll();
		PriceService.Status now = status.get();
		if (now == null || !now.references().containsKey(row.id())) { return; }
		Long[] prices = now.references().get(row.id());
		List<ReferencePrices.Option> options = ReferencePrices.shipped().options(row.id());
		ReferencePrices.Option used = ReferencePrices.shipped().picked(row);
		int alch = now.highAlch(row.id());
		List<Line> lines = new ArrayList<>(options.size() + 1);
		for (int i = 0; i < options.size() && i < prices.length; i++) {
			ReferencePrices.Option option = options.get(i);
			Line line = new Line(option.words, option.level, prices[i], option.productId, used == option);
			line.setEnabled(prices[i] != null);
			lines.add(line);
		}
		lines.sort(Comparator.comparing((Line line) -> line.price, Comparator.nullsLast(Comparator.reverseOrder())));
		lines.add(0, new Line(HIGH_ALCH, 0, alch > 0 ? Long.valueOf(alch) : null, 0, used == null));
		FontMetrics fm = getFontMetrics(WORDS);
		int words = 0;
		gpWidth = getFontMetrics(SMALL).stringWidth("gp each");
		for (Line line : lines) {
			words = Math.max(words, fm.stringWidth(line.words));
			gpWidth = Math.max(gpWidth, fm.stringWidth(line.gp));
		}
		// Words, a gap, the level under its caption, a gap, the price, the right edge.
		width = Math.max(LEAST_WIDTH, WORDS_X + words + 8 + 24 + 10 + gpWidth + 6);
		add(new Header());
		for (Line line : lines) {
			add(line);
		}
	}

	@Override
	public void setPopupMenuVisible(boolean visible) {
		if (visible && !isPopupMenuVisible()) { fill(); }
		super.setPopupMenuVisible(visible);
	}

	/** To the left, over the game, as the settings menu's side list opens: the sidebar stands at the right edge. */
	@Override
	protected Point getPopupMenuOrigin() {
		return new Point(-getPopupMenu().getPreferredSize().width - 3, super.getPopupMenuOrigin().y);
	}

	private static void right(Graphics g, String text, int end, int baseline) {
		g.drawString(text, end - g.getFontMetrics().stringWidth(text), baseline);
	}

	private static Graphics2D smooth(Graphics g) {
		Graphics2D d = (Graphics2D) g.create();
		d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		return d;
	}

	private int gpEnd() { return width - 6; }

	private int levelEnd() { return gpEnd() - gpWidth - 10; }

	/** The grey caption line over the columns. */
	private final class Header extends JComponent {
		@Override
		public Dimension getPreferredSize() { return new Dimension(width, 18); }

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D d = smooth(g);
			d.setFont(SMALL);
			d.setColor(ColorScheme.LIGHT_GRAY_COLOR.darker());
			d.drawString(HEADER, 5, 12);
			right(d, "level", levelEnd(), 12);
			right(d, "gp each", gpEnd(), 12);
			d.dispose();
		}
	}

	/** One choice: tick, picture, words, level, gp. The look and feel paints the row and its highlight. */
	final class Line extends JMenuItem {
		final String words;
		final int level;
		@Nullable
		final Long price;
		final String gp;
		final int productId;
		final boolean ticked;
		@Nullable
		private final AsyncBufferedImage picture;

		private Line(String words, int level, @Nullable Long price, int productId, boolean ticked) {
			this.words = words;
			this.level = level;
			this.price = price;
			this.gp = price == null ? MovementMath.DASH : AmountMask.amount(hide, MovementMath.formatExact(price));
			this.productId = productId;
			this.ticked = ticked;
			picture = productId == 0 ? itemManager.getImage(ItemID.COINS, 10000, false) : itemManager.getImage(productId);
			if (picture != null) { picture.onLoaded(this::repaint); }
			addActionListener(e -> pick.accept(productId));
		}

		@Override
		public Dimension getPreferredSize() { return new Dimension(width, LINE); }

		@Override
		protected void paintComponent(Graphics g) {
			super.paintComponent(g);
			Graphics2D d = smooth(g);
			Color text = isEnabled() ? Color.WHITE : ColorScheme.MEDIUM_GRAY_COLOR;
			if (ticked) {
				d.setColor(ColorScheme.LIGHT_GRAY_COLOR);
				d.setStroke(new BasicStroke(2f));
				d.drawPolyline(new int[]{5, 8, 13}, new int[]{11, 14, 8}, 3);
			}
			BufferedImage image = picture;
			if (image != null) {
				double scale = (double) PICTURE / Math.max(image.getWidth(), image.getHeight());
				int w = (int) Math.round(image.getWidth() * scale);
				int h = (int) Math.round(image.getHeight() * scale);
				d.drawImage(image, PICTURE_X + (PICTURE - w) / 2, (LINE - h) / 2, w, h, null);
			}
			d.setFont(WORDS);
			int baseline = (LINE - d.getFontMetrics().getHeight()) / 2 + d.getFontMetrics().getAscent();
			d.setColor(text);
			d.drawString(words, WORDS_X, baseline);
			right(d, gp, gpEnd(), baseline);
			if (level > 0) {
				d.setColor(isEnabled() ? ColorScheme.LIGHT_GRAY_COLOR : text);
				right(d, Integer.toString(level), levelEnd(), baseline);
			}
			d.dispose();
		}
	}
}
