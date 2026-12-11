package com.bankpricemovement;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;

/**
 * What an open Items row shows under its face when the item has a price chart (release 1.3.0, contract
 * {@code docs/handoff/contract-1.3.0-row-chart-2026-12-10.md}): the plot, the range buttons (a
 * {@link BankHistoryView.RangeBar}, the one child), the low-to-high bar and the text lines, painted by this one component. Its
 * height depends on the row - whether it holds more than one, how many note lines it needs - and never on the data, so the row
 * does not jump when the prices arrive.
 *
 * <p>The range's first price is a dashed line; the price line and its fill are the up colour above it and the down colour
 * below it. The high and the low carry a grey dot and a compact figure, the last point a dot with a halo. The pointer on the
 * plot shows the nearest point and turns line 1 into its date and price. While the amounts are hidden every figure is
 * masked; dates, the percentage and the shape stay.
 */
final class RowChartBlock extends JPanel {
	static final int W = MovementRowPanel.INNER_WIDTH;
	private static final int TOP = 4;
	private static final int H = 56;
	private static final int LOW = TOP + H + 2;
	private static final int BAR = LOW + 17;
	private static final int ONE = BAR + 20;
	private static final int LINE = 15;
	private static final Font TEXT = Widgets.sans(12);
	private static final Font SMALL = Widgets.sans(11);
	private static final Font MARK = Widgets.sans(10);
	private static final Color GREY = ColorScheme.LIGHT_GRAY_COLOR;

	private final boolean hide;
	private final String price;
	@Nullable
	private final String have;
	/** The note lines: the parts note and the places note on one line when both fit, else each word-wrapped to the block. */
	private final List<String[]> notes = new ArrayList<>(3);
	private final BankHistoryView.RangeBar<PriceHistoryRange> bar;
	private PriceHistoryRange range;
	@Nullable
	private PriceSeries s;
	private long t0;
	private long lo;
	private long hi;
	private int hover = -1;
	/** The two points the player clicked to measure between, as indexes of {@link #s}; -1 = not pinned. */
	private int pinA = -1;
	private int pinB = -1;
	/** Told when the first point is pinned and when the last is cleared: the row takes its right-click menu off meanwhile. */
	private final Runnable onPin;
	private boolean empty;

	RowChartBlock(MovementRow row, boolean hide, ViewOptions view, PriceHistoryRange start,
		Consumer<PriceHistoryRange> onPick, Runnable onPin) {
		super(null);
		this.hide = hide;
		this.onPin = onPin;
		setOpaque(false);
		price = amount(MovementMath.formatExact(row.unitPrice())) + " gp each";
		have = row.quantity() < 2 ? null : MovementRowPanel.L_HAVE + " " + AmountMask.quantity(hide,
			MovementMath.formatExact(row.quantity())) + " = " + amount(MovementMath.formatExact(row.holdingValue())) + " gp";
		String parts = MovementRowPanel.partsLine(row);
		if (parts.startsWith(MovementRowPanel.PARTS_PREFIX)) {
			parts = (row.parts().size() > 1 || row.parts().get(0).quantity > 1L ? "Parts: " : "Part: ")
				+ parts.substring(MovementRowPanel.PARTS_PREFIX.length());
		}
		String where = view.countInventory() || view.countGrandExchange() || row.pouchQuantity() > 0
			? MovementRowPanel.splitLine(row, hide) : "";
		FontMetrics fm = MovementRowPanel.metrics(TEXT);
		if (!parts.isEmpty() && !where.isEmpty() && fm.stringWidth(parts) + 8 + fm.stringWidth(where) <= W) {
			notes.add(new String[]{parts, where});
		} else {
			for (String note : new String[]{parts, where}) {
				StringBuilder line = new StringBuilder();
				for (String word : note.split(" ")) {
					if (line.length() > 0 && fm.stringWidth(line + " " + word) > W) {
						notes.add(new String[]{line.toString(), null});
						line.setLength(0);
					}
					line.append(line.length() > 0 ? " " : "").append(word);
				}
				if (line.length() > 0) { notes.add(new String[]{line.toString(), null}); }
			}
		}
		setPreferredSize(new Dimension(W, ONE + LINE * (1 + (have == null ? 0 : 1) + notes.size()) + 2));
		bar = new BankHistoryView.RangeBar<>(PriceHistoryRange.values(), r -> r.label, onPick, 16, 11);
		bar.setBounds(0, BAR, W, 16);
		add(bar);
		show(start, null, 0L);
		MouseAdapter pointer = new MouseAdapter() {
			@Override
			public void mouseMoved(MouseEvent e) { hover(at(e)); }

			@Override
			public void mouseExited(MouseEvent e) { hover(-1); }

			/**
			 * A left press on the plot pins a point and a second pins the other; with both pinned a press anywhere on the
			 * block clears, and so does the x with one.
			 */
			@Override
			public void mousePressed(MouseEvent e) {
				if (!SwingUtilities.isLeftMouseButton(e)) { return; }
				int at = at(e);
				if (pinB >= 0 || (pinA >= 0 && e.getY() >= LOW && e.getY() < BAR && e.getX() >= W - 14)) {
					pin(-1, -1);
				} else if (at >= 0) {
					pin(pinA < 0 ? at : pinA, pinA < 0 || at == pinA ? -1 : at);
				}
			}
		};
		addMouseMotionListener(pointer);
		addMouseListener(pointer);
	}

	/** The index of the point under the pointer, or -1 off the plot or with nothing drawn. */
	private int at(MouseEvent e) {
		double at = (e.getX() - 1.5) / (W - 3.0);
		return s == null || e.getY() < TOP || e.getY() >= TOP + H ? -1
			: s.nearest(t0 + Math.round(Math.max(0.0, Math.min(1.0, at)) * range.days * 86_400L));
	}

	/** Sets the pinned points. While one is pinned the row's right-click menu stays shut over the block. */
	private void pin(int a, int b) {
		boolean was = pinA >= 0;
		pinA = a;
		pinB = b;
		if (was != a >= 0) { onPin.run(); }
		repaint();
	}

	/** Whether a point is pinned. */
	boolean pinned() { return pinA >= 0; }

	/** Whether both ends of a measure are pinned. */
	boolean measured() { return pinB >= 0; }

	/** Takes the pinned points off; the live dot is back. */
	void clear() {
		if (pinA >= 0) { pin(-1, -1); }
	}

	private void hover(int at) {
		if (at != hover) {
			hover = at;
			repaint();
		}
	}

	private String amount(String text) { return AmountMask.amount(hide, text); }

	/**
	 * Draws {@code points} as the chart of {@code picked}, whose window ends at {@code end}; null says the prices are on their
	 * way, and fewer than two points say there were no trades in the range.
	 */
	void show(PriceHistoryRange picked, @Nullable PriceSeries points, long end) {
		range = picked;
		empty = points != null && points.size() < 2;
		s = empty ? null : points;
		hover = -1;
		pin(-1, -1);
		bar.light(picked, Collections.emptySet());
		if (s != null) {
			t0 = end - picked.days * 86_400L;
			long pad = Math.max(1L, Math.round((points.high() - points.low()) * 0.12));
			lo = points.low() - pad;
			hi = points.high() + pad;
		}
		repaint();
	}

	private double x(long t) { return 1.5 + (W - 3.0) * (t - t0) / (range.days * 86_400.0); }

	private double y(long p) { return TOP + 11 + (H - 15) * (1.0 - (p - lo) / (double) (hi - lo)); }

	/**
	 * What the row under the plot says while the pointer is on the plot - the point's date, its price and how many traded in
	 * its step - or null while it is not. {@code step} 0 is the full wording; 1 drops the weekday and 2 also shortens the
	 * price, for a row too wide for the block.
	 */
	@Nullable
	String[] readout(int step) {
		// One point pinned and the pointer not on another: the row names the pinned point and asks for the second.
		boolean first = pinA >= 0 && (hover < 0 || hover == pinA);
		int i = first ? pinA : hover;
		if (i < 0) { return null; }
		String pattern = (step == 0 ? "EEE " : "") + (range.days < 8 ? "d MMM HH:mm" : "d MMM");
		return new String[]{Instant.ofEpochSecond(s.t[i]).atZone(ZoneId.systemDefault()).format(
			DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)),
			amount(step < 2 ? MovementMath.formatExact(s.p[i]) : MovementMath.formatGp(s.p[i])) + " gp",
			first ? "click a 2nd" : s.v[i] < 0L ? "" : MovementMath.formatExact(s.v[i]) + " traded"};
	}

	/**
	 * The measure between the pinned point and the second pin - or, until there is one, the point under the pointer: how
	 * far apart, the gp difference and the percent, from the earlier to the later; null with nothing to measure.
	 */
	@Nullable
	String[] measure(boolean compact) {
		int to = pinB >= 0 ? pinB : hover;
		if (pinA < 0 || to < 0 || to == pinA) { return null; }
		int a = Math.min(pinA, to);
		int b = Math.max(pinA, to);
		long diff = s.p[b] - s.p[a];
		long seconds = s.t[b] - s.t[a];
		boolean days = seconds >= 172_800L;
		long n = Math.round(seconds / (days ? 86_400.0 : 3_600.0));
		return new String[]{n + (days ? " days" : n == 1L ? " hour" : " hours"),
			AmountMask.change(hide, compact ? MovementRowPanel.signedGp(diff)
				: (diff > 0L ? "+" : "") + MovementMath.formatExact(diff) + " gp"),
			s.p[a] == 0L ? MovementMath.DASH : MovementMath.formatPct(100.0d * diff / s.p[a], diff), diff < 0L ? "-" : ""};
	}

	/** What line 1 says: the row's exact price, and the range's change once the prices are in; the two always fit. */
	String[] lineOne() {
		if (s == null) { return new String[]{price, ""}; }
		long change = s.last() - s.first();
		String move = (change == 0L ? "" : AmountMask.change(hide, MovementRowPanel.signedGp(change)) + "  ")
			+ (s.first() == 0L ? MovementMath.DASH : MovementMath.formatPct(100.0d * change / s.first(), change));
		FontMetrics fm = MovementRowPanel.metrics(TEXT);
		// A price in the billions beside a long change: the word "each" goes so the two never touch.
		return new String[]{fm.stringWidth(price) + fm.stringWidth(move) + 6 > W ? price.replace(" each", "") : price, move};
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		Graphics2D g2 = (Graphics2D) g.create();
		g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		String low = "Low";
		String high = "High";
		FontMetrics small = g2.getFontMetrics(SMALL);
		FontMetrics big = g2.getFontMetrics(TEXT);
		String[] m = measure(false);
		if (m != null && small.stringWidth(m[0]) + big.stringWidth(m[1]) + big.stringWidth(m[2]) + 26 > W) { m = measure(true); }
		String[] at = m == null && s != null ? readout(0) : null;
		for (int step = 1; at != null && step < 3 && small.stringWidth(at[0]) + small.stringWidth(at[2])
			+ g2.getFontMetrics(TEXT).stringWidth(at[1]) + 12 > W; step++) {
			at = readout(step);
		}
		if (m != null) {
			plot(g2);
			Color move = Widgets.move(m[3].isEmpty() ? 1 : -1, Widgets.Kind.FIGURE);
			int right = W - 14 - big.stringWidth(m[2]);
			text(g2, m[2], TEXT, move, W - 14, LOW, 1);
			text(g2, m[1], TEXT, move, (small.stringWidth(m[0]) + right) / 2, LOW, 0);
			low = m[0];
			high = "x";
		} else if (at != null) {
			plot(g2);
			int from = small.stringWidth(at[0]);
			text(g2, at[1], TEXT, Color.WHITE, (from + W - small.stringWidth(at[2])) / 2, LOW, 0);
			low = at[0];
			high = at[2];
		} else if (s == null) {
			text(g2, empty ? "No trades in this range" : "Loading prices...", SMALL, GREY, W / 2, TOP + H / 2 - 5, 0);
		} else {
			plot(g2);
			low += " " + amount(MovementMath.formatGp(s.low()));
			high += " " + amount(MovementMath.formatGp(s.high()));
			int x0 = small.stringWidth(low) + 6;
			int x1 = W - small.stringWidth(high) - 6;
			g2.setColor(new Color(75, 75, 75));
			g2.fillRect(x0, LOW + 6, Math.max(0, x1 - x0 + 1), 2);
			g2.setColor(Color.WHITE);
			g2.fillRect(x0 + (int) ((x1 - x0) * s.marker()) - 1, LOW + 3, 3, 8);
		}
		text(g2, low, SMALL, GREY, 0, LOW + 1, -1);
		text(g2, high, SMALL, GREY, W, LOW + 1, 1);
		String[] one = lineOne();
		text(g2, one[0], TEXT, Color.WHITE, 0, ONE, -1);
		if (s != null) {
			text(g2, one[1], TEXT, Widgets.move(Long.signum(s.last() - s.first()), Widgets.Kind.FIGURE), W, ONE, 1);
		}
		int top = ONE + LINE;
		if (have != null) {
			text(g2, have, TEXT, GREY, 0, top, -1);
			top += LINE;
		}
		for (String[] note : notes) {
			text(g2, note[0], TEXT, GREY, 0, top, -1);
			if (note[1] != null) { text(g2, note[1], TEXT, GREY, W, top, 1); }
			top += LINE;
		}
		g2.dispose();
	}

	/** Text with its ascent's top at {@code top}; {@code align} -1 starts at x, 1 ends at x, 0 centres on it. */
	private static void text(Graphics2D g, String text, Font font, Color colour, int x, int top, int align) {
		g.setFont(font);
		g.setColor(colour);
		FontMetrics fm = g.getFontMetrics();
		g.drawString(text, x - (align + 1) * fm.stringWidth(text) / 2, top + fm.getAscent());
	}

	private static Color alpha(Color c, int a) { return new Color(c.getRGB() & 0xFFFFFF | a << 24, true); }

	private void plot(Graphics2D g) {
		int n = s.size();
		Color up = Widgets.move(1, Widgets.Kind.FIGURE);
		Color down = Widgets.move(-1, Widgets.Kind.FIGURE);
		double base = y(s.first());
		Path2D.Double line = new Path2D.Double();
		line.moveTo(x(s.t[0]), base);
		for (int i = 0; i < n; i++) {
			line.lineTo(x(s.t[i]), y(s.p[i]));
		}
		Path2D.Double area = new Path2D.Double(line);
		area.lineTo(x(s.t[n - 1]), base);
		area.lineTo(x(s.t[0]), base);
		Shape clip = g.getClip();
		int b = (int) Math.ceil(base);
		for (int side = 0; side < 2; side++) {
			g.setClip(clip);
			g.clipRect(0, side == 0 ? TOP : b, W, side == 0 ? b - TOP : TOP + H - b);
			g.setColor(alpha(side == 0 ? up : down, 46));
			g.fill(area);
			g.setColor(side == 0 ? up : down);
			g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
			g.draw(line);
		}
		g.setClip(clip);
		g.setColor(new Color(130, 130, 130));
		BasicStroke dashes = new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{3f, 3f}, 0f);
		g.setStroke(dashes);
		g.draw(new Line2D.Double(0, base, W, base));
		g.setStroke(new BasicStroke(1f));
		Color end = s.last() < s.first() ? down : up;
		dot(g, x(s.t[n - 1]), y(s.last()), 4.5, alpha(end, 70));
		dot(g, x(s.t[n - 1]), y(s.last()), 2.2, end);
		int hiAt = 0;
		int loAt = 0;
		for (int i = 1; i < n; i++) {
			hiAt = s.p[i] > s.p[hiAt] ? i : hiAt;
			loAt = s.p[i] < s.p[loAt] ? i : loAt;
		}
		for (int i : hiAt == loAt ? new int[]{hiAt} : new int[]{hiAt, loAt}) {
			double py = y(s.p[i]);
			dot(g, x(s.t[i]), py, 1.6, GREY);
			String figure = amount(MovementMath.formatGp(s.p[i]));
			double top = i == hiAt ? py - 11 : py + 3;
			int w = g.getFontMetrics(MARK).stringWidth(figure);
			text(g, figure, MARK, GREY, (int) Math.min(Math.max(x(s.t[i]) - w / 2.0, 1), W - w - 10),
				(int) Math.max(TOP, top + 10 > TOP + H ? py - 12 : top), -1);
		}
		int to = pinB >= 0 ? pinB : hover;
		if (pinA >= 0 && to >= 0 && to != pinA) {
			g.setColor(Widgets.CHART_COLOUR_DEFAULT);
			g.setStroke(dashes);
			g.draw(new Line2D.Double(x(s.t[pinA]), y(s.p[pinA]), x(s.t[to]), y(s.p[to])));
		}
		for (int i : new int[]{pinA, pinB}) {
			if (i >= 0) {
				dot(g, x(s.t[i]), y(s.p[i]), 4.2, ColorScheme.DARKER_GRAY_COLOR);
				dot(g, x(s.t[i]), y(s.p[i]), 3.2, Widgets.CHART_COLOUR_DEFAULT);
			}
		}
		// The live dot: off while a measure is pinned at both ends, back as soon as it is cleared.
		if (hover >= 0 && pinB < 0 && hover != pinA) {
			dot(g, x(s.t[hover]), y(s.p[hover]), 6.5, alpha(Color.WHITE, 60));
			dot(g, x(s.t[hover]), y(s.p[hover]), 2.5, Color.WHITE);
		}
	}

	private static void dot(Graphics2D g, double x, double y, double r, Color colour) {
		g.setColor(colour);
		g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
	}
}
