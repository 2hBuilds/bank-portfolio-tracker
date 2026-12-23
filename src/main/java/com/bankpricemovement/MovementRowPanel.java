package com.bankpricemovement;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import net.runelite.api.Constants;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.LinkBrowser;

/**
 * One bank item in the sidebar list: a 213 x 62 card with the item's picture on the left and THREE text lines
 * beside it (the Q4 format, {@code docs/handoff/row-format-Q4-2026-09-20.md}, over addendum N section 2 "Rows"
 * and section 4.5, the "Ticker" row; {@code docs/bank-price-movement-addendum-N-2026-09-09.md}). This anatomy
 * OVERRIDES contract C31's 213 x 40 strip and its two-number line.
 *
 * <pre>
 * +-+----+-----------------------------------+
 * |#|    | Divine ranging poti...(3)         |
 * |#|icon| 32.3k           +3.0k      +10.2% |
 * |#|    | 7 x 4,618       +428              |
 * +-+----+-----------------------------------+
 * </pre>
 *
 * <p><b>Which line says what.</b> Line 1 is the name, the row's headline. Line 2 is the STACK: what the whole
 * holding is worth, then what the holding moved and the percentage. Line 3 is ONE item: the working behind
 * line 2 - "7 x 4,618" - and what one item moved. The two gp figures stand in one right-aligned
 * {@link Fit#gpColumn}, the stack's directly over the item's, which is the whole point of the arrangement: a
 * reader who wants the per-item number never has to divide.
 *
 * <p>The user rejected every single-line version of this for exactly that reason - a row printing a per-ITEM
 * price beside an "x7" and then a per-ITEM gp move "makes the user have to do mental math" - and the three
 * lines are what pay for it, at 14 px of extra height per row.
 *
 * <p><b>The word "Total" is gone, and that undoes Q4.6 / AN2 and AN6</b> (addendum AO, line AO2). The Q4
 * format opened line 2 with "226k Total", and AN6 then made that word UNCONDITIONAL on the user's own
 * instruction, because a build that printed it only where it fitted dropped it on exactly the richest rows.
 * The user has now seen the word in a client over a real bank - "1,851 Total", "68.6k Total", "5,750 Total"
 * down the page - and asked for it to be removed. So line 2 is the stack's value and the two figure columns,
 * nothing else, and the argument AN6 won is simply no longer being had: the label is not conditional, it does
 * not exist. What told a reader which figure was which is now the arrangement alone - line 2's number is the
 * big one and line 3 spells out the sum it came from - and the block the cell opens still labels every figure
 * in words ({@link #detail}). This is recorded rather than quietly applied because a format that loses a word
 * it once argued for reads as a bug to the next person who opens the file.
 *
 * <p><b>One look, since addendum O</b> ({@code docs/bank-price-movement-addendum-O-2026-09-09.md}, line O1).
 * Addendum N built this row in two designs behind a switch so the user could pick a winner; the user picked
 * Ticker - "i prefer the ticker look" (2026-09-09) - so the row now always prints the PAIR, the gp change and
 * then the percentage, both in the move's colour, and the two-design enum, its config item and the "one
 * loud number" branches are gone. The row's figures are the product and are not hideable: addendum O's three
 * show/hide switches are the hero CARD's, and never reach a row ({@link HeroVisibility}). Nothing here reads the
 * ORDERING either - it decided which figure LOOK A printed, and with that look deleted the row stopped varying
 * with it, so the quality pass of 2026-09-10 took the parameter out rather than leaving a recorded value no one
 * drew (the panel decides a rebuild from the filter it built the page from).
 *
 * <p><b>The rail, and why movers only.</b> The 3 px left edge is
 * {@code PROGRESS_COMPLETE_COLOR.darker()} for a rise, {@code PROGRESS_ERROR_COLOR.darker()} for a fall and
 * the card's own grey - invisible - for a flat row, a row with no baseline and a row with no price. A quiet
 * day is a quiet list. It is a {@link javax.swing.border.MatteBorder} through {@link Widgets#card}, not a
 * painted rectangle, so it survives every hover repaint without a custom {@code paintComponent}.
 *
 * <p><b>Width.</b> The row is pinned to {@link #ROW_WIDTH} x {@link #ROW_HEIGHT} and the text block gets
 * {@link #TEXT_WIDTH}. The right-hand figures are no longer FITTED, they are COLUMNS: {@link Fit#gpColumn} and
 * {@link Fit#pctColumn} are pinned widths, so the two lines' figures line up whatever they say, and the left of
 * each line is fitted into what the columns leave. That is what replaced the M4 count idiom - under it the
 * stack text was added only when it happened to fit, and a figure that comes and goes down a list reads as a
 * bug. (That rule is about the COLUMNS and still holds; the word addendum AN argued the same way about is a
 * separate question, and AO2 answered it by deleting the word outright rather than making it conditional
 * again.) The name is fitted to the whole {@link #TEXT_WIDTH} through {@link Widgets#setFittedName}, which keeps a
 * potion's dose when it has to cut ("Super combat pot...(4)"), because the four doses are otherwise cut to one
 * identical headline. Everything cut is whole in the block the row opens.
 *
 * <p><b>The picture.</b> {@code ItemManager.getImage(id, quantity, stackable)} answers an
 * {@link AsyncBufferedImage} that may still be blank
 * ({@code runelite-client/src/main/java/net/runelite/client/game/ItemManager.java:527-529}: filled in later
 * on the client thread); {@link AsyncBufferedImage#addTo(JLabel)} ({@code AsyncBufferedImage.java:88-91})
 * registers the repaint for when it lands, which is how {@code GrandExchangeItemPanel.java:105} and
 * {@code LootTrackerBox.java:304} show theirs. The reference is kept on the row (the manager's cache holds
 * 128 images, {@code ItemManager.java:221-222}) so the picture survives the cache moving on.
 *
 * <p><b>Mouse.</b> The hover colour and the click are on the row AND on every child: a component with a
 * tooltip becomes its own mouse target (playbook 7.5), so a listener on the row alone would lose the hover
 * the moment the pointer crossed onto the name. Hover is {@code DARKER_GRAY_HOVER_COLOR}, RuneLite's paired
 * hover for a {@code DARKER_GRAY} card (N section 2). There is no zebra any more - every card is
 * {@code DARKER_GRAY} on the {@code DARK_GRAY} ground with a 2 px gutter between them - so {@code setStripe}
 * and {@code stripe()} are gone with it.
 *
 * <p>Right-click opens a {@link JPopupMenu} through {@code setComponentPopupMenu} (the
 * {@code LootTrackerBox.java:310-312} idiom, inherited by the children) with the TWO entries of addendum K8,
 * unchanged: the item's page on the Grand Exchange site - the place the guide price on this row actually
 * comes from - and its price history on the wiki, both through {@link LinkBrowser#browse}. The tests hand in
 * their own browser through the package-private constructor; the public ones use RuneLite's.
 *
 * <p><b>Guide prices (addendum K), as they stood a window earlier (addendum L, contract 1.1.2).</b> The unit price is
 * the Jagex GUIDE price - what the in-game Grand Exchange, the GE web site and RuneLite's own tooltip all show - and
 * "then" is that same table as it stood at least the window's span earlier. So the tooltip names the figure ("Guide
 * price:") and stamps the baseline with the day the table's own {@code %LAST_UPDATE%} claims ("1d ago (07 Sep): 1,124
 * gp", L7) - never a revision's publication clock, which says nothing about which prices the reader is looking at -
 * and since the wiki saves several tables a day the open block adds that table's own time ({@link #detail}).
 *
 * <p>The block the row opens stays load-bearing, for a narrower reason than before. Its figures are EXACT and
 * the face's are not: {@code signedGp} prints "+3.4k" where the block prints "+3,432", because a gp column
 * wide enough for five digits and a comma does not fit beside a {@link Fit#pctColumn}. Every figure on the face
 * was already compact - the prices, the stack total - so the loss is one step further in the same direction,
 * but it IS a loss of precision on the face and the block is where the reader gets it back.
 *
 * <p><b>That block is written the first time the row opens, not when the row is built</b> (addendum AS,
 * {@code docs/handoff/plan-AS-bank-hold-2026-09-21.md} section 2.1). Every build from AI to AR wrote it in the
 * constructor and hid it, on the belief that a label costs nothing while it is invisible. It does not: a label
 * turns HTML into a view tree the moment it is handed the text, shown or not - {@code BasicLabelUI} answers
 * every "text" change with {@code BasicHTML.updateRenderer} (JDK 17), and the {@code FlatLabelUI} under
 * RuneLite's look and feel does the same - and the lag investigation measured that at about 1 MB and 1 ms a row,
 * some 181 ms and 275 MB of garbage for the 250-row page a bank change rebuilds, nearly all of it for blocks
 * nobody had opened. So the row still builds the LABEL, empty and hidden, because it has to be a child from the
 * start - the click that shuts an open block and the right-click menu are installed on every child as the row
 * is built - and what waits is the TEXT. {@link #applyExpansion()} writes it on the first opening, before it
 * measures the block, so the cell still grows in one beat and to the height it always grew to. A row rebuilt
 * from a seam that says it is open writes it as it is built; shutting the block keeps it; a second opening
 * reuses it. (The long hover description no sidebar drew was written for every row too, until it was deleted.)
 *
 * <p>The change is signed by the gp figure, not by the percentage (L2): a fall too small to survive
 * truncation still reads "-0.0%" and still paints red, exactly as the GE site's own row does. A GRADED row
 * (contract 1.2.0) is signed by its MOVE instead ({@link #signSource}): its gp figure is rounded to whole gp and a
 * cheap item's small move can round to 0 while the percentage does not, which would have printed an unsigned grey
 * "0.4%" - so the sign, the colour and the rail follow the move, and only a move of exactly zero is flat.
 *
 * <p><b>Three switches are handed to the row</b> ({@link ViewOptions}, at build time - a row is built once and
 * never re-read, so a switch that moves rebuilds the page). The two texts written later since addendum AS, the
 * open block and the long description, are written from the switches the row was handed and kept, so a late
 * text says exactly what an early one would have. There were four until addendum AO: the fourth was
 * {@code holdingOnRows}, which chose between the per-stack reading and the per-item one because only one of
 * them fitted on a 48 px row, and the three-line face prints BOTH. It reached nothing here after the Q4
 * format and the key is now deleted (AO1), so its bullet, the {@code priceText}, {@code gpText} and
 * {@code quantityText} statics and the private {@code holding} predicate that read it have gone with it.
 *
 * <ul>
 * <li><b>Untradeables</b> (Q5, as addendum R rewrote them;
 * {@code docs/bank-price-movement-addendum-R-2026-09-11.md}). A stack the Grand Exchange does not trade has no
 * guide price OF ITS OWN, and the service values it one of two ways (the parts one always since addendum AV, the
 * alch one only with {@code countUntradeables} on) and says
 * which through the row's source. When RuneLite can take the item apart ({@code ItemMapping}) the row is worth
 * what its tradeable PARTS are worth - a Crystal body is three Crystal armour seeds, R2 - so it has a real
 * baseline and a real move and it paints EXACTLY as a guide row does: price, gp figure, percentage, rail. Only
 * its tooltip says where the figure came from, in one line under the price ({@link #partsLine}, R4). When
 * nothing can take it apart the row is its High Alchemy value ({@link MovementRow.PriceSource#ALCH}), which is
 * a constant and not a series: line 2 prints that price exactly as it prints a guide price and, where the two
 * move figures would be, a small grey "alch" tag instead of a pair of dashes - because the dash means "not
 * known yet" everywhere else on this panel and this figure is never coming - and the open block says the whole of
 * it in a sentence ({@link #ALCH_NOTE}) rather than stamping a baseline day and a change that cannot
 * exist.</li>
 * <li><b>Live prices</b> (addendum T, line T6; {@code docs/bank-price-movement-addendum-T-2026-09-12.md}; contract
 * 1.2.0, line L5). A row the service priced from today's trades paints exactly as a guide row does - same price line,
 * same gp figure, same percentage, same rail - because a live price is a price and a tag on every liquid row would be
 * a tag on most of the list. The ONE thing a graded row can add to its face is a WORD in the free slot under the
 * percentage ({@link #slotWord}): "low vol 3", "spread 55%", "last 1d ago" for a figure that is soft,
 * "no trades" for a row with no figure at all - 11 px, the slot's grey, nothing else about the row changed by a pixel
 * (the user's pick, option a). The open block is where the figure is explained, in one sentence about both sides
 * ({@link #provenance}) and the last print of each. Since addendum U (line U3) the window line also stamps the day
 * the ROW compared against ({@link #stampedDay}) rather than the guide's baseline day, because the two are
 * different days whenever Jagex has not yet published today's table.</li>
 * <li><b>Inventory and worn gear</b> (addendum Y, line Y3). Nothing on the FACE moves: a merged stack is one row
 * with the combined quantity, which is what the row would have drawn had the bank held them all. The open block is
 * where the merge is explained, in one line under the holding ({@link #splitLine}), and only on a row that is not
 * entirely in the bank. Since 1.0.9 part 3 the line can end with the items in the player's Grand Exchange offers
 * ("2 in the Grand Exchange"), under "Include Grand Exchange offers".</li>
 * </ul>
 *
 * <p>EDT only, like every Swing component.
 */
public class MovementRowPanel extends JPanel {
	/** The row's width: the sidebar's content width (contract C28/C31). */
	public static final int ROW_WIDTH = Widgets.CONTENT_WIDTH;
	/**
	 * The row's height (the Q4 format, over addendum N section 2 and section 3.4 and contract C31's 40): 3 px
	 * of top padding, the name line, the stack line, the item line and 2 px below. It was 48 while the face
	 * carried two lines; the third costs 14 px, which is the price of never making the reader divide.
	 */
	public static final int ROW_HEIGHT = 62;
	/**
	 * The picture cell: exactly the size the client draws an item sprite at ({@link Constants#ITEM_SPRITE_WIDTH}
	 * x {@link Constants#ITEM_SPRITE_HEIGHT}, 36 x 32), named from the client rather than typed so the two can
	 * never drift apart again.
	 *
	 * <p>They did once. Addendum AN narrowed this cell to 32 to give the text block 4 px, on the theory that a
	 * sprite's edges are mostly transparent and only a whip or a godsword would notice. The first live look said
	 * otherwise (addendum AP): the label centres the picture, so 2 px went off EACH side, and the client paints
	 * a stackable item's quantity - "32590" on a stack of water runes, "5000" on lizardman fangs - hard against
	 * the sprite's LEFT edge, so every stack number in the list lost part of its first digit. It is the only
	 * number on the row the game draws rather than this class, and cutting it is worse than cutting a name.
	 */
	public static final int ICON_WIDTH = Constants.ITEM_SPRITE_WIDTH;
	public static final int ICON_HEIGHT = Constants.ITEM_SPRITE_HEIGHT;
	/**
	 * How far right of its frame's natural place every picture is drawn, so the ARTWORK - not the frame - stands
	 * midway between the rail and the name (addendum AR).
	 *
	 * <p>The client does not centre an item's artwork in its 36 px frame. Measured on the user's own screenshot
	 * of four rows, the art's centre sat at x = 15 of the frame on three of them (two potions and a stack of
	 * unidentified minerals) and at 13 on the fourth, where the frame's middle is 17.5. With the frame itself
	 * centred (addendum AQ) the pictures therefore still read 3 px left of the middle - which is what the user
	 * saw and asked about. It is a property of the game's item art, the same in the bank and the inventory, and
	 * nearly constant across items, so one constant corrects it; centring each item on its own visible pixels
	 * would not work, because a stackable's quantity is painted into the same image and would drag it sideways.
	 *
	 * <p>The air is taken from the gap after the picture, not the text: {@link #GAP} drops by exactly this much,
	 * so {@link #TEXT_WIDTH} and every name keep their room. The frame's right-hand columns are the ones the art
	 * leaves empty, so nothing drawn comes closer to the name than the art's own margin.
	 *
	 * <p><b>2, and not the 3 the measurement gave.</b> Addendum AR landed 3; the user looked at it in the client
	 * and said "shift it 2 pixels to the left" (AR3), then "shift it 1 pixel to the right" (AR4). The eye in the
	 * client is the judge of where a picture looks centred - the measurement was four rows of one screenshot, and
	 * a picture is weighed by where its mass sits, not by its bounding box - so this is the user's number, and the
	 * test that pins it says so.
	 */
	static final int ART_NUDGE = 2;
	/** The picture's cell: the whole sprite, right-aligned, with {@link #ART_NUDGE} of air on its left. */
	static final int PICTURE_WIDTH = ICON_WIDTH + ART_NUDGE;
	/** The wiki's price-history page for one item, followed by the item id (K8). */
	public static final String WIKI_ITEM_URL = "https://prices.runescape.wiki/osrs/item/";
	/**
	 * The Grand Exchange site's item page, followed by the item id (K8). The same address the calibration
	 * probe read "Green hat 1,086, today -38 gp (-3%)" off, which is the figure this row now shows.
	 */
	public static final String GE_ITEM_URL = "https://secure.runescape.com/m=itemdb_oldschool/viewitem?obj=";
	/** The second right-click entry's text. */
	public static final String OPEN_WIKI = "Open price history on the wiki";
	/** The first right-click entry's text: where the guide price on this row is published. */
	public static final String OPEN_GE = "Open on the Grand Exchange";
	/**
	 * What an untradeable row prints where the two move figures go (Q5): a word, not a dash. Lower case and
	 * grey, so it reads as a label on the price beside it rather than as a figure of its own.
	 *
	 * <p>Only an ALCH row wears it. A row valued at its tradeable parts has a move like any other and prints one
	 * (R4, {@link #partsLine}).
	 */
	public static final String ALCH_TAG = "alch";
	/**
	 * How a parts row's line in the open block opens (R4), before the parts themselves: the same "Untradeable - " the alch
	 * sentence opens with, because the two are the same fact told about two different valuations.
	 */
	public static final String PARTS_PREFIX = "Untradeable - valued as its parts: ";
	/** The open block's line for an untradeable bond (release 1.2.4): the one rule that prices it. */
	public static final String BOND_NOTE = "Untradeable - valued at 90% of a tradeable bond";
	/**
	 * The places a merged stack can be, as the split line names them (addendum Y, line Y3;
	 * {@code docs/bank-price-movement-addendum-Y-2026-09-13.md}). Each is a suffix on its own figure, so the line
	 * reads "3 in bank, 1 in inventory, 1 worn, 2 in the Grand Exchange" - "worn" without a preposition because that
	 * is the word the game's own tab uses and "in worn gear" reads like a fourth container. The Grand Exchange is
	 * the fourth place (1.0.9 part 3), named in full because "in exchange" is not a phrase a player uses.
	 */
	public static final String IN_BANK = " in bank";
	public static final String IN_INVENTORY = " in inventory";
	public static final String WORN = " worn";
	public static final String IN_EXCHANGE = " in the Grand Exchange";
	public static final String IN_POUCH = " in bond pouch";

	/**
	 * The card's padding inside the coloured edge (N section 3.4): 213 - 3 - 3 - 6 = 201 px of inner width.
	 *
	 * <p>The LEFT inset is one half of the picture's frame, and {@link #GAP} is the other: the two are equal so
	 * the picture stands exactly midway between the rail and the text (addendum AQ, the user: "the edge of the
	 * green line and the start of the words ... solve for the middle point between them and have all imgs at the
	 * center point"). The Q4 format had them at 2 and 4, which put every picture 1 px left of the middle before
	 * the name's own first-letter margin made it look like two.
	 */
	private static final Insets PADDING = new Insets(3, 3, 2, 6);
	/**
	 * The face's own box, inside the card's rail and padding (AI). Every build before AI pinned {@code this}
	 * to {@link #ROW_WIDTH} x {@link #ROW_HEIGHT} and laid the icon and the text straight into it; the face now
	 * holds exactly that box, so a collapsed row is the same arrangement of the same pixels. The Q4 format grew
	 * the box - a third text line - and changed nothing about the seam.
	 */
	static final int INNER_WIDTH = ROW_WIDTH - Widgets.EDGE_WIDTH - PADDING.left - PADDING.right;
	static final int FACE_HEIGHT = ROW_HEIGHT - PADDING.top - PADDING.bottom;
	/** Air between the face and the detail block of an open row, in px. */
	private static final int DETAIL_GAP = 4;
	/**
	 * Air on the left of the detail block's text, in px. The block starts at the very edge of the label, and the
	 * first letter of "Worth now" and "Was" (a W, whose left stroke is its outermost ink) lost its stroke there in
	 * the client. The user's own number; the HTML's width is cut by the same amount so the right edge is unchanged.
	 */
	static final int DETAIL_LEFT = 2;
	/**
	 * Between the picture's cell and the text block. Addendum AQ made it equal to {@code PADDING.left} (3), which
	 * centred the FRAME; addendum AR moved {@link #ART_NUDGE} of it to the other side of the picture, to centre
	 * the ARTWORK where the user's eye puts it. The total either side of the picture is unchanged, so the text
	 * never moved.
	 */
	private static final int GAP = 3 - ART_NUDGE;
	/**
	 * What the three text lines share: the row minus the rail, the padding, the picture and the gap after it.
	 * 213 - 3 - 3 - 6 - (36 + 2) - 1 = 162, against the 156 the two-line face had and the 124-134 px the name had
	 * before addendum N. The 6 px came from the left margins (the padding and the gap); addendum AN took 4 more
	 * from the picture and addendum AP gave them back, because the picture could not spare them.
	 */
	static final int TEXT_WIDTH = ROW_WIDTH - Widgets.EDGE_WIDTH - PADDING.left - PADDING.right
		- PICTURE_WIDTH - GAP;
	/**
	 * Between the stack's value on the left of line 2 and the figures on the right. Six again, as it was before
	 * the Q4 format: it was cut to three only to buy the four px {@code GP_COLUMN} (now {@link Fit#gpColumn}) needed once line 2 carried a
	 * five-character stack value, a word, a five-character gp figure and a percentage all at once, and addendum
	 * AO took the word away. Line 2 has 31 px back, so the gap is the one the rest of the panel uses rather than
	 * the narrowest one that fitted.
	 */
	private static final int LINE2_GAP = 6;
	/** Between a gp figure and whatever stands to its right - the percentage on line 2, the spacer on line 3. */
	private static final int FIGURE_GAP = 6;
	/**
	 * The widest gp figures {@link #signedGp} can print, as shapes: the gp figure's box on BOTH figure lines is the widest of
	 * these measured at the size the player chose, plus {@link #FIGURE_GAP} ({@link Fit#gpColumn}; release 1.2.1 - it was a
	 * typed 42 until then). It is a column and not a fitted label because the point of the Q4 format is that the stack's move
	 * stands directly over one item's: two right-aligned labels of the same width do that on every row of the list, and two
	 * fitted ones would wander by a few px per row and read as a wobble.
	 *
	 * <p>At Normal it measures 42: the 36 px {@link #signedGp}'s widest output is at 10 px, plus {@link #FIGURE_GAP}. The
	 * widest is not the obvious one: {@code QuantityFormatter} caps a compact amount at five characters, so "+1.00m" (what
	 * 999,999,999 comes out as) and "+1.66m" both measure 36 and nothing measures more. It was 38 when this format was first
	 * drawn, which held every figure in the fixture and clipped a real bank's millions to "-1.6...". That is why
	 * {@link #signedGp} is compact in the thousands as well: without it the column wants 48 and there is not 48 to give. The
	 * shapes use the widest digit, so a face whose digits differ in width is held too.
	 */
	private static final String[] GP_WIDEST = {"+8.88m", "+88.8m", "+888m", "+8.88b", "+88.8b", "+888k", "+8.8k", "+888"};
	/**
	 * The widest percentages {@link #changeText} can print, as shapes: the percentage's box, the outermost column on line 2,
	 * is the widest of these measured in the bold face at the size the player chose ({@link Fit#pctColumn}). At Normal it
	 * measures 54: the worst cases are "-100.0%", "+1000%" and "+9999%", each exactly 54 at 15 px bold; a plus is 4 px wider
	 * than a minus, so "+100.0%" is 58 and did NOT fit - every rise of a hundred percent or more was cut to "+157..." until
	 * addendum AT made the face's percentage compact past a hundred ({@link MovementMath#formatPctCompact}), whose longest
	 * forms the first three are (the fourth is the one the column was first sized by, which a fall of a hundred percent does not
	 * print - it reads "-100%" - and which is a pixel wider than the rest at 17 px).
	 */
	private static final String[] PCT_WIDEST = {"+88.8%", "+8888%", "+888k%", "-100.0%"};
	/**
	 * The least room the word under the percentage is given, right-aligned under it ({@link #slotWord}): the 54 px the slot
	 * was before release 1.2.1. A Small percentage's own column is narrower than that (44), so the right-hand columns of BOTH
	 * lines are at least this wide ({@link Fit#rightBlock}) with the percentage at their right end: the gp figures of line 2
	 * and line 3 stay one over the other, and a long word keeps its room, whatever the percentage's size.
	 */
	static final int WORD_SLOT = 54;
	/**
	 * The multiplication sign of line 3's working. A lower-case ASCII "x" and deliberately not "&times;": these
	 * faces are bitmap at these sizes and their glyph for it is unreliable, and a row is the wrong place to
	 * discover that on someone else's machine.
	 */
	private static final String TIMES = "x";

	/** T3 of addendum N section 3.2: the item name, bold, white, the row's headline. */
	private static final int NAME_SIZE = 14;
	/**
	 * T4, as the Q4 format reassigned it: the STACK's value, line 2's opening figure. One step down from 14,
	 * which is what the word "Total" beside it was paid for. Addendum AO deleted the word and left the size
	 * where it was: the size is not an argument about the word, it is what keeps line 2's figure the second
	 * loudest thing on the row behind the name, and raising it now would be a change to the drawn row that
	 * nobody asked for.
	 */
	private static final int PRICE_SIZE = 13;
	/** T7: line 3's working, and the {@value #ALCH_TAG} tag standing in for an untradeable row's figures. */
	private static final int SMALL_SIZE = 11;
	/*
	 * The percentage and the gp figures have no size of their own here since release 1.2.1: the player chooses one of four
	 * ({@link ChangeSize}), 15 px bold and 10 px at Normal. The percentage is the biggest face on the row and the one the eye
	 * is meant to land on first - the user tried it against a same-sized gp figure and asked for the two to "be more isolated
	 * from each other", and SIZE is what separated them - and the gp figures were 12 (N section 4) and then, once there were
	 * two of them stacked in one column beside a 15 px percentage, 10.
	 */
	/** T6: the two right-click entries, the same face the sort menu one control row away is drawn in. */
	private static final int MENU_SIZE = 12;

	/**
	 * The row's four fixed faces, derived ONCE. A page is up to {@link BankPriceMovementPanel#ROWS_PER_PAGE} rows and a
	 * rebuild happens on every bank change, so deriving fonts per row was 1,500 {@code Font.deriveFont} calls per
	 * deposit; a {@link Font} is immutable and shared by design. The two sized faces are derived once per size, in
	 * {@link Fit}.
	 */
	private static final Font NAME_FONT = Widgets.sansBold(NAME_SIZE);
	private static final Font PRICE_FONT = Widgets.sans(PRICE_SIZE);
	private static final Font SMALL_FONT = Widgets.sans(SMALL_SIZE);
	private static final Font MENU_FONT = Widgets.sans(MENU_SIZE);
	/**
	 * The faces a grade word is tried at, largest first (contract 1.2.0, L5): the 11 px of line 3's working, then 10 and 9. A
	 * word is drawn at the first that holds it whole in the slot under the percentage ({@link Fit#rightBlock}, 54 px at the
	 * sizes before release 1.2.1), which is the
	 * 11 px of every word but the longest - "last 10h ago" to "last 23h ago" measure 59 at 11 px in the Swing sans this
	 * plugin draws in and 58 at 10, so they step on to 9 - because the face is the platform's logical one and no table of
	 * widths measured on one machine holds on another (the 10 px step is there for a face a pixel wider than this one;
	 * {@link #alignBaselines} makes the same point about descents). Never an ellipsis in practice: the shortest
	 * face holds every word the grade can say, which a test measures.
	 */
	private static final Font[] WORD_FONTS = {SMALL_FONT, Widgets.sans(10), Widgets.sans(9)};

	/**
	 * What one pair of sizes - the gp figures', the percentage's - means for the row's geometry (release 1.2.1), measured ONCE
	 * from the real faces and kept: the two faces, the two columns, and the heights of the three lines and of the row. None of
	 * it depends on what a row says, only on the sizes, so every row of a list is the same height and the same columns
	 * whatever it holds - a row with no gp move to print is as tall as one with a seven-character move.
	 *
	 * <p>The row is {@link #ROW_HEIGHT} at Normal / Normal and grows by exactly what the bigger faces need beyond what Normal
	 * needs ({@link #stacked}): the name, line 2 (the tallest of the stack value, the gp figure and the percentage, each lifted
	 * onto the line's baseline as {@link #alignBaselines} lifts it) and line 3 (the working or the gp figure, the taller)
	 * stacked. At Normal / Normal that is no growth by construction, on any face, so the row is the one every earlier release
	 * drew.
	 */
	static final class Fit {
		/** The gp figures' face, plain, at the gp size. */
		final Font gpFont;
		/** The percentage's face, bold, at the percentage size. */
		final Font pctFont;
		/** The gp figure's box on both figure lines: its widest text, with {@link #FIGURE_GAP} of air to its right. */
		final int gpColumn;
		/** The percentage's box on line 2: its widest text. */
		final int pctColumn;
		/** The width both lines give what stands right of the gp column: {@link #pctColumn}, or {@link #WORD_SLOT} if more. */
		final int rightBlock;
		/** Line 2's height: the tallest of its three figures. */
		final int line2;
		/** Line 3's height: the taller of the working and the gp figure. */
		final int line3;
		/** The face's height, in px: {@link #FACE_HEIGHT} at Normal / Normal, more when the faces need it. */
		final int faceHeight;

		private Fit(ChangeSize gp, ChangeSize pct) {
			gpFont = Widgets.sans(gp.gpPx());
			pctFont = Widgets.sansBold(pct.pctPx());
			gpColumn = widest(gpFont, GP_WIDEST) + FIGURE_GAP;
			pctColumn = widest(pctFont, PCT_WIDEST);
			rightBlock = Math.max(pctColumn, WORD_SLOT);
			int[] lines = lines(gpFont, pctFont);
			line2 = lines[0];
			line3 = lines[1];
			faceHeight = FACE_HEIGHT + Math.max(0, stacked(lines) - stacked(lines(Widgets.sans(ChangeSize.NORMAL.gpPx()),
				Widgets.sansBold(ChangeSize.NORMAL.pctPx()))));
		}

		/**
		 * Lines 2 and 3's heights for a pair of faces. Line 2 is the tallest of its three labels as {@link #alignBaselines}
		 * leaves them - each lifted by the deepest descent on the line less its own - and line 3 the taller of the working's
		 * 11 px and the gp figure.
		 */
		private static int[] lines(Font gpFont, Font pctFont) {
			FontMetrics price = metrics(PRICE_FONT);
			FontMetrics gpm = metrics(gpFont);
			FontMetrics pctm = metrics(pctFont);
			int deepest = Math.max(price.getDescent(), Math.max(gpm.getDescent(), pctm.getDescent()));
			return new int[]{
				Math.max(price.getHeight() + deepest - price.getDescent(),
					Math.max(gpm.getHeight() + deepest - gpm.getDescent(), pctm.getHeight())),
				Math.max(metrics(SMALL_FONT).getHeight(), gpm.getHeight())};
		}

		/** The name, line 2 and line 3 stacked: what the face needs, its own air not counted. */
		private static int stacked(int[] lines) { return metrics(NAME_FONT).getHeight() + lines[0] + lines[1]; }

		private static int widest(Font face, String[] shapes) {
			FontMetrics fm = metrics(face);
			int widest = 0;
			for (String shape : shapes) {
				widest = Math.max(widest, fm.stringWidth(shape));
			}
			return widest;
		}
	}

	/** The faces' metrics are asked of one label that is never shown, which is how every fit in this panel measures. */
	private static JLabel measuring;
	/** One {@link Fit} per pair of sizes, made when first asked for. */
	private static final Fit[] FITS = new Fit[ChangeSize.values().length * ChangeSize.values().length];

	static synchronized FontMetrics metrics(Font face) {
		if (measuring == null) {
			measuring = new JLabel();
		}
		return measuring.getFontMetrics(face);
	}

	/** The {@link Fit} of one pair of sizes, measured the first time and kept. */
	static synchronized Fit fit(ChangeSize gp, ChangeSize pct) {
		int slot = gp.ordinal() * ChangeSize.values().length + pct.ordinal();
		if (FITS[slot] == null) {
			FITS[slot] = new Fit(gp, pct);
		}
		return FITS[slot];
	}

	/**
	 * How tall every row is at these sizes, in px, closed: {@link #ROW_HEIGHT} at Normal / Normal and a little more when the
	 * bigger faces need it. Asked by the panel for its own estimate of how tall a list is.
	 */
	public static int rowHeight(@Nullable ChangeText style) {
		ChangeText s = style == null ? ChangeText.DEFAULT : style;
		return fit(s.gp(), s.pct()).faceHeight + PADDING.top + PADDING.bottom;
	}

	/**
	 * How many times {@link #detail} has run in this JVM - the evidence addendum AS is judged on. Only the tests read it: a page
	 * of rows built and thrown away must leave it where it was, and opening one row must move it by exactly one. A count rather
	 * than a look at the label, because a text that was built and then thrown away costs just as much and leaves no label behind.
	 *
	 * <p>Atomic because the builder is a public static a test may call from any thread. The cost is one increment per text
	 * written, and a row writes at most one.
	 */
	private static final AtomicLong DETAIL_BUILDS = new AtomicLong();

	private final MovementRow row;
	/** Kept so the sprite stays referenced while the row is on screen (see the class comment). */
	@Nullable
	private final AsyncBufferedImage icon;
	private final Consumer<String> browser;
	private final JLabel iconLabel;
	private final JLabel nameLabel;
	/** Line 2's opening figure. The Q4 format made it the STACK's value; the field keeps its older name. */
	private final JLabel priceLabel;
	private final JLabel changeLabel;
	/** Line 2's gp figure: what the whole STACK moved. Line 3's is built in {@link #itemLine} and not kept. */
	private final JLabel gpLabel;
	private final Color rail;
	/**
	 * The window, the baseline day and the switches this row was built under. Kept since addendum AS because two
	 * texts are now written AFTER the constructor - the open block and the long description - and each has to say
	 * exactly what it would have said had it been written in the constructor. All three are immutable values, so
	 * a late text and an early one are the same text.
	 */
	@Nullable
	private final MovementWindow window;
	@Nullable
	private final LocalDate thenDay;
	/** The baseline table's own time, unix seconds, which the open block prints beside {@link #thenDay}; 0 = unknown. */
	private final long thenSeconds;
	private final ViewOptions view;
	/** 1.1.0 part E: whether this row prints its masks in place of every amount and quantity ({@link AmountMask}). */
	private final boolean hide;
	/** Release 1.2.1: how big the gp figures and the percentage are drawn on this row, and how bright the gp figures are. */
	private final ChangeText style;
	/** This row's height closed, in px: {@link #rowHeight(ChangeText)} for {@link #style}, the same for every row of a list. */
	private final int closedHeight;
	/** The {@link #ROW_HEIGHT} px cell every build before AI called the row: the picture, the name, the figures. */
	private final JPanel face;

	/**
	 * The block under the face, shown only while the row is open (AI). EMPTY until the row is first opened
	 * (addendum AS): {@link #applyExpansion()} writes its text then, and never again.
	 */
	private final JLabel detailLabel;
	/**
	 * Whether {@link #detailLabel} carries its text yet (addendum AS). Set on the first opening and never cleared,
	 * because shutting the block only hides it: a second opening shows the same text rather than parsing the same
	 * HTML a second time.
	 */
	private boolean detailBuilt;

	/** Release 1.3.0: where the price chart comes from; null = this row never charts. */
	@Nullable
	private PriceHistoryClient history;
	/** What to chart, a part a line - the wiki id, then the factor each price is scaled by, num over den - or null for nothing. */
	@Nullable
	private long[][] chart;
	/** The chart's block, made when the row is first opened; null until then. */
	@Nullable
	private RowChartBlock chartBlock;
	/** True once the prices could not be had or held fewer than two points: the row shows its text block. */
	private boolean chartFailed;
	/** Counts the requests this row made, so only the last one's answer is drawn. */
	private int loadTicket;
	private MouseAdapter pointer;
	/** The row's right-click menu; taken off the row while a point is pinned on its chart, so that click clears instead. */
	private JPopupMenu menu;

	/** Where this row's clicked/unclicked state lives, so it survives the next publish rebuilding the page. */
	private final Expansion expansion;
	private boolean hovered;

	/** Contract C31's constructor: no baseline day known, so the tooltip stamps the "then" line with "-". */
	public MovementRowPanel(MovementRow row, @Nullable AsyncBufferedImage icon, MovementWindow window) {
		this(row, icon, window, null);
	}

	/**
	 * The list builder's constructor.
	 *
	 * <p>Since addendum O the row's face does not vary with the ORDERING at all - it always prints the gp figure
	 * and the percentage (O1) - so the sort the page was built under is no longer carried down here. What still
	 * decides whether a built page has to be rebuilt is the panel's business, and it reads it from the filter it
	 * built the page from ({@code BankPriceMovementPanel.onRows}).
	 *
	 * @param thenDay the UTC calendar day whose guide table {@link MovementRow#thenPrice()} came from - the day
	 *                the table's own {@code %LAST_UPDATE%} names, which is what {@code Status.thenDay()} carries
	 *                (L7); null = not known yet, and the tooltip stamps "-"
	 */
	public MovementRowPanel(MovementRow row, @Nullable AsyncBufferedImage icon, MovementWindow window,
		@Nullable LocalDate thenDay) {
		this(row, icon, window, thenDay, 0L, ViewOptions.DEFAULT, LinkBrowser::browse, null, false,
			ChangeText.DEFAULT);
	}

	/**
	 * The full list builder's constructor.
	 *
	 * @param thenDay     the UTC calendar day whose guide table {@link MovementRow#thenPrice()} came from - the day
	 *                    the table's own {@code %LAST_UPDATE%} names (L7); null = not known yet, and the tooltip
	 *                    stamps "-"
	 * @param thenSeconds the baseline table's own time ({@code %LAST_UPDATE%}, unix seconds) - {@code Status
	 *                    .baselineRevisionSeconds()} - which the open block prints beside the day ("06 Oct 21:35 UTC"),
	 *                    because since the wiki saves eight tables a day a date no longer names one; 0 prints the day
	 *                    alone, as every build before it did
	 * @param options     the view switches the page is being built under; null reads as {@link ViewOptions#DEFAULT}.
	 *                    NOTHING on the face reads them since the Q4 format - whether an untradeable stack is LISTED
	 *                    at all is the service's decision (Q5), and the three-line face prints both the stack and
	 *                    the item reading, which is what left {@code holdingOnRows} with nothing to choose and is
	 *                    why addendum AO could delete that key outright. A live row paints exactly as a guide row does
	 *                    (T6), and a merged stack is drawn as the one stack it is, so the face still reads only the one
	 *                    switch
	 * @param browser     what the two right-click entries hand their URL to; the tests record, the client browses
	 * @param expansion   where the row's clicked/unclicked state (addendum AG) lives - the PANEL's, so it outlives the
	 *                    rebuild every publish performs; null gives the row one of its own, which is what every caller
	 *                    that never rebuilds a page wants - the row then simply starts short and toggles for as long as
	 *                    it exists
	 * @param hideAmounts whether every gp amount and every quantity this row prints reads its fixed mask
	 *                    ({@link AmountMask}) - the stack value, the stack's and the item's gp move, line 3's working, and the
	 *                    open block's figures - while the name, the percentage and the dates stay. False draws the row as it
	 *                    was drawn before the eye existed. The PICTURE is the caller's to choose (the plain one, with no
	 *                    stack number on it, is what the panel hands a hidden row)
	 * @param style       how big the gp figures and the percentage are drawn and how bright the gp figures are (the List options
	 *                    menu's three settings); null reads as {@link ChangeText#DEFAULT}, which draws every row as it was drawn
	 *                    before they existed - but for the gp figures' colour, which is a little brighter by default
	 */
	MovementRowPanel(MovementRow row, @Nullable AsyncBufferedImage icon, MovementWindow window,
		@Nullable LocalDate thenDay, long thenSeconds, @Nullable ViewOptions options, Consumer<String> browser,
		@Nullable Expansion expansion, boolean hideAmounts, @Nullable ChangeText style) {
		this.row = Objects.requireNonNull(row, "row");
		this.hide = hideAmounts;
		this.style = style == null ? ChangeText.DEFAULT : style;
		Fit fit = fit(this.style.gp(), this.style.pct());
		this.closedHeight = fit.faceHeight + PADDING.top + PADDING.bottom;
		this.icon = icon;
		this.browser = Objects.requireNonNull(browser, "browser");
		this.expansion = expansion == null ? new OwnExpansion() : expansion;
		// AS: kept rather than spent here - the open block and the long description are both written later.
		this.window = window;
		this.thenDay = thenDay;
		this.thenSeconds = thenSeconds;
		this.view = options == null ? ViewOptions.DEFAULT : options;
		this.rail = railColor(row);

		// AI: the cell is a FACE over a DETAIL block, both inside the one card border, so an opened row grows
		// downward as a single cell with its rail running the whole new height - rather than a second widget
		// appearing under a row that stayed 48 px. The face is what every build before AI called the row, and
		// it keeps its exact geometry, which is what lets a collapsed list stay pixel-identical.
		setLayout(new BorderLayout(0, 0));
		setBorder(Widgets.card(rail, PADDING));
		setBackground(ColorScheme.DARKER_GRAY_COLOR);

		face = transparent(new BorderLayout(GAP, 0));
		Widgets.fixed(face, INNER_WIDTH, fit.faceHeight);
		add(face, BorderLayout.NORTH);

		// AI: the detail, under the face and inside the same border - created here, EMPTY and hidden, and given
		// its text on the row's first opening (addendum AS, applyExpansion). The LABEL cannot wait: the click
		// listener and the right-click menu are installed on every child below, and a block added later would
		// carry neither, so a click on an open block would no longer shut it. The TEXT can: this comment used to
		// say a hidden label costs nothing and that its height had to be measurable before the click, and
		// neither was true - a label parses its HTML the moment it is handed it, shown or not, which was the lag
		// of every bank change, and the height is only ever measured AT an opening, where the text is now
		// written first, so the cell still grows in one beat.
		detailLabel = Widgets.label("", SMALL_FONT, ColorScheme.LIGHT_GRAY_COLOR);
		detailLabel.setVerticalAlignment(SwingConstants.TOP);
		detailLabel.setBorder(new EmptyBorder(DETAIL_GAP, DETAIL_LEFT, 0, 0));
		detailLabel.setVisible(false);
		add(detailLabel, BorderLayout.CENTER);
		Widgets.fixed(this, ROW_WIDTH, closedHeight);

		iconLabel = new JLabel();
		// RIGHT, in a cell ART_NUDGE wider than the sprite: the whole sprite is drawn (AP) and the air goes on
		// its left, which is what puts the game's off-centre artwork in the middle (AR).
		iconLabel.setHorizontalAlignment(SwingConstants.RIGHT);
		iconLabel.setVerticalAlignment(SwingConstants.CENTER);
		Widgets.fixed(iconLabel, PICTURE_WIDTH, ICON_HEIGHT);
		if (icon != null) {
			icon.addTo(iconLabel);
		}
		face.add(iconLabel, BorderLayout.WEST);

		// Line 1: the name across the whole block - the row's headline, and the only thing on its line. Fitted
		// through setFittedName, so a potion keeps its dose when it is cut (all four of "Super combat potion(1..4)"
		// are wider than the block, and the plain cut made one string of them).
		nameLabel = Widgets.label("", NAME_FONT, Color.WHITE);
		Widgets.setFittedName(nameLabel, row.name(), TEXT_WIDTH);

		// Line 2 is the STACK. The right-hand columns are built first because the left is fitted into what they
		// leave: the percentage, the gp figure beside it - or, on an untradeable row, the grey "alch" tag
		// standing in for both (Q5).
		Color moveColour = textChangeColor(row);
		changeLabel = isAlch(row)
			? Widgets.label(ALCH_TAG, SMALL_FONT, ColorScheme.LIGHT_GRAY_COLOR)
			: Widgets.label(changeText(row), fit.pctFont, moveColour);
		// AL: the gp figure takes the quiet role - the same green or red, mixed toward the row's background - so
		// the percentage beside it is the one the eye lands on. The user, looking at a full list: "the change in
		// gp ... and the percent change ... be more isolated from each other". Since release 1.2.1 how far toward it
		// is the player's to choose (the brightness setting).
		gpLabel = Widgets.label(AmountMask.change(hide, stackGp(row)), fit.gpFont,
			quietChangeColor(row, this.style.brightness()));
		// Every gap on this line is an inset and never a layout hgap: BorderLayout charges its hgap for the WEST
		// and the EAST child alike, so a 6 px hgap here would quietly cost 12 px and the fit would hand the
		// price 6 px it does not have (measured, 2026-09-09, when the block was 156 px wide: the widest gp row
		// asked for 160 of it).
		JPanel figures = transparent(new BorderLayout(0, 0));
		figures.setBorder(new EmptyBorder(0, LINE2_GAP, 0, 0));
		gpLabel.setHorizontalAlignment(SwingConstants.RIGHT);
		gpLabel.setBorder(new EmptyBorder(0, 0, 0, FIGURE_GAP));
		Widgets.fixed(gpLabel, fit.gpColumn, gpLabel.getPreferredSize().height);
		figures.add(gpLabel, BorderLayout.WEST);
		changeLabel.setHorizontalAlignment(SwingConstants.RIGHT);
		Widgets.fixed(changeLabel, fit.pctColumn, changeLabel.getPreferredSize().height);
		figures.add(changeLabel, BorderLayout.EAST);
		if (fit.rightBlock > fit.pctColumn) {
			// A percentage narrower than the word slot under it (Small): the air goes between the two figures, so the
			// percentage keeps the right edge and line 3's gp figure still stands under line 2's.
			figures.add(Widgets.fixed(transparent(new BorderLayout(0, 0)), fit.rightBlock - fit.pctColumn, 1),
				BorderLayout.CENTER);
		}

		// ...then the stack's value into what the columns left. AO2 took the word "Total" off this line, so the
		// price is fitted to the whole of the rest of it; the fit stays because the columns are pinned and the
		// price is the only thing on the row that can be asked to give way. Nothing in a real bank reaches it -
		// the widest stack value measures 36 and this leaves far more - but the day a formatter grows a
		// character, a cut price is a readable failure and an overlap is not.
		priceLabel = Widgets.label("", PRICE_FONT, Color.WHITE);
		Widgets.setFitted(priceLabel, AmountMask.amount(hide, stackText(row)), TEXT_WIDTH - figures.getPreferredSize().width);

		JPanel line2 = transparent(new BorderLayout(0, 0));
		line2.add(priceLabel, BorderLayout.WEST);
		line2.add(figures, BorderLayout.EAST);

		JPanel line3 = itemLine(row, hide, fit, this.style.brightness());
		// Line 2's three labels only: line 3 is a line of its own, below them, and has nothing to sit level with.
		alignBaselines(priceLabel, gpLabel, changeLabel);

		JPanel text = transparent(new BorderLayout(0, 0));
		text.add(nameLabel, BorderLayout.NORTH);
		text.add(line2, BorderLayout.CENTER);
		text.add(line3, BorderLayout.SOUTH);
		face.add(text, BorderLayout.CENTER);

		// K8's two entries, in the order a reader wants them: first where this row's number is published, then
		// the history behind it. Unchanged by addendum N.
		// Both items set their font: a menu item that is given none inherits the look and feel's default, which
		// under RuneLiteLAF is the 16 px bitmap RuneScape face - so these two would be drawn in a different
		// typeface from the sort menu one control row away (which sets Widgets.sans(12)).
		menu = new JPopupMenu();
		menu.setBorder(new EmptyBorder(5, 5, 5, 5));
		JMenuItem openGe = new JMenuItem(OPEN_GE);
		openGe.setFont(MENU_FONT);
		openGe.addActionListener(e -> openGrandExchange());
		menu.add(openGe);
		JMenuItem open = new JMenuItem(OPEN_WIKI);
		open.setFont(MENU_FONT);
		open.addActionListener(e -> openWiki());
		menu.add(open);
		setComponentPopupMenu(menu);

		pointer = new MouseAdapter() {
			@Override
			public void mouseEntered(MouseEvent e) { setHovered(true); }

			@Override
			public void mouseExited(MouseEvent e) { setHovered(false); }

			/**
			 * AG: the left button toggles the hover's length. The right button is untouched - it opens the two
			 * entries of K8 through {@code setComponentPopupMenu}, and a popup trigger must never also toggle.
			 */
			@Override
			public void mouseClicked(MouseEvent e) {
				if (SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger()
					&& e.getSource() instanceof JComponent && !inChart(e.getSource())) {
					// A measure pinned at both ends is cleared by a click anywhere on the row; the row stays open.
					if (chartBlock != null && chartBlock.measured()) {
						chartBlock.clear();
					} else {
						toggleExpanded((JComponent) e.getSource(), e);
					}
				}
			}

			/** A right click anywhere on the row clears a measure, at one point or two (the menu is off meanwhile). */
			@Override
			public void mouseReleased(MouseEvent e) {
				if (chartBlock != null && SwingUtilities.isRightMouseButton(e)) { chartBlock.clear(); }
			}
		};
		addMouseListener(pointer);
		for (JComponent c : children()) {
			wire(c);
		}
		clearHovers();
		// AI: draw whatever the seam already says. A page is rebuilt from new instances on every publish - a
		// refresh, a bank opening, the half-hourly recheck - so a row whose item the reader had opened must
		// come back OPEN. Without this the cell stood 48 px tall while expanded() answered true, and the next
		// click would have closed a row that looked shut: two clicks to reopen it. Since addendum AS this is
		// also where such a row writes its block, so a page costs one block per row the reader has OPEN and
		// none for the rest.
		applyExpansion();
	}

	/**
	 * A row says nothing on hover (AI). Its description is the block the click opens, so a tooltip would be a
	 * second copy of it - and a hover over every row the pointer crossed is what the reader asked to be rid of.
	 *
	 * <p>Called once, at the end of construction, because two of the labels give themselves a hover:
	 * {@code Widgets.setFittedName} and {@code Widgets.setFitted} hang the FULL text on any label they have to
	 * cut, which is how a cut name and a cut price would still have spoken. A silent row has to be silent
	 * wherever the pointer can land on it.
	 */
	private void clearHovers() {
		setToolTipText(null);
		for (JComponent c : children()) {
			c.setToolTipText(null);
		}
	}

	/** The label column of the open cell (AK), in the order the block prints them. */
	public static final String L_NOW = "Worth now";
	public static final String L_WAS = "Was";
	public static final String L_HAVE = "You have";
	/** The change's label carries its WINDOW, so the figure beside it says what it is measuring: "Change 7d". */
	public static final String L_CHANGE = "Change ";
	/**
	 * What an untradeable stack's cell says under its figures (AK). It does NOT repeat the value - "Worth now"
	 * is two lines above it.
	 */
	public static final String ALCH_NOTE = "Untradeable - High Alchemy value, not in the movement figures";

	/**
	 * The open cell's description (addendum AK): four labelled lines, and a note only where one carries
	 * something the four cannot.
	 *
	 * <pre>
	 * Worth now    4,618 gp each
	 * Was          4,190 gp  (19 Sep)
	 * You have     7  =  32,326 gp
	 * Change 1d    +428 each  +10.2%
	 * </pre>
	 *
	 * <p><b>Why it was rewritten.</b> Until AK this block was the old hover's prose, and the user could not read
	 * it: "Live traded price: 4,618 gp (buy 4,796, sell 4,440; 6,565 traded yesterday)" is seventy-five
	 * characters in a cell about thirty-two wide, so it wrapped three times and the figure that mattered was
	 * buried inside its own parenthesis. A label column fixes both faults - the eye runs down one edge instead
	 * of hunting along a sentence, and every line carries one idea.
	 *
	 * <p><b>The change names its window</b> ({@link #L_CHANGE} plus {@code window.label()}), the user's own
	 * correction: a line reading "Change" beside a figure says nothing about whether it is a day's move or half
	 * a year's, and the lit chip is at the top of the sidebar rather than beside the number.
	 *
	 * <p><b>The buy/sell spread is gone.</b> It was the densest thing here and it serves a flipper, who has the
	 * Grand Exchange open anyway; the traded VOLUME survives as a note, because that is what says whether a live
	 * price can be trusted. Nothing else was dropped: an alch row still says it is untradeable, a parts row
	 * still names its parts, a carried stack still says where it is, and a row the live rule refused still says
	 * which check refused it.
	 *
	 * <p>A table rather than padded spaces, because these faces are proportional: "You have" and "Was" are
	 * different widths in pixels however many spaces follow them, and only a column lines the figures up.
	 *
	 * <p><b>A row writes this once, on its first opening</b> (addendum AS; {@link #applyExpansion()}), and not as
	 * it is built: a label turns the HTML into a view tree the moment it is handed it, and a page of 250 rows was
	 * paying for 250 blocks nobody had opened. Every call is counted ({@link #detailBuilds()}), which is how the
	 * tests prove that a page writes none.
	 *
	 * <p><b>The "Was" line names the table's TIME</b> (contract 1.1.2): "4,190 gp (06 Oct 21:35 UTC)" when
	 * {@code thenSeconds} is the baseline table's own time and the line is the guide's, because the wiki saves eight
	 * tables a day and a date alone no longer says which one the row compared against. A live row's traded day is a
	 * whole UTC day and keeps its date alone.
	 *
	 * @param thenSeconds the baseline table's own time, unix seconds ({@code Status.baselineRevisionSeconds()}); 0 or a
	 *                    time on another day than {@code thenDay} prints the day alone
	 * @param showName whether to bold the item's name above the table - true only when the row's face had to cut
	 *                 it, which is the one case a reader cannot read it from the cell they are looking at
	 */
	public static String detail(MovementRow row, @Nullable MovementWindow window, @Nullable LocalDate thenDay,
		long thenSeconds, @Nullable ViewOptions options, boolean showName) {
		return detail(row, window, thenDay, thenSeconds, options, showName, false);
	}

	/**
	 * {@link #detail} while the amounts are HIDDEN (1.1.0 part E): the same four lines and notes with every gp amount and
	 * every quantity of the player's replaced by its mask ({@link AmountMask}) - "Worth now (five dots) gp each", "Was (five dots) gp
	 * (19 Sep)", "You have (three dots) = (five dots) gp", "Change 1d (three dots) each +10.2%" - and the split note's quantities too. The dates,
	 * the percentage and the notes' words stay. Market facts - how many of an item traded yesterday, how many of a part one
	 * untradeable item reverts to - say nothing about the player's holding and are left as they are.
	 */
	public static String maskedDetail(MovementRow row, @Nullable MovementWindow window, @Nullable LocalDate thenDay,
		long thenSeconds, @Nullable ViewOptions options, boolean showName) {
		return detail(row, window, thenDay, thenSeconds, options, showName, true);
	}

	private static String detail(MovementRow row, @Nullable MovementWindow window, @Nullable LocalDate thenDay,
		long thenSeconds, @Nullable ViewOptions options, boolean showName, boolean hide) {
		Objects.requireNonNull(row, "row");
		DETAIL_BUILDS.incrementAndGet();
		ViewOptions view = options == null ? ViewOptions.DEFAULT : options;
		boolean live = view.livePrices();
		boolean alch = isAlch(row);
		// The defaulted window is used by BOTH lines that name one - the "Was" day and the "Change" label. They
		// read a null window the same way or the block would say "Change 1d" over a day D1 never chose.
		MovementWindow w = window == null ? MovementWindow.DEFAULT : window;

		StringBuilder sb = new StringBuilder(384);
		sb.append("<html><div width=\"").append(INNER_WIDTH - DETAIL_LEFT).append("\">");
		if (showName) {
			sb.append("<b>").append(Widgets.escapeHtml(row.name())).append("</b>");
		}
		sb.append("<table cellpadding=0 cellspacing=0>");

		cell(sb, L_NOW, row.unitPrice() == null
			? MovementMath.DASH : (hide ? AmountMask.AMOUNT : MovementMath.formatExact(row.unitPrice())) + " gp each", null);

		// A graded row with no figure (contract 1.2.0, "no trades") has nothing it was compared against, so its Was line is
		// the dash alone - a day in brackets would claim a comparison nothing made.
		GradedMove graded = live ? row.graded() : null;
		boolean noFigure = graded != null && !graded.hasFigure();
		if (!alch) {
			cell(sb, L_WAS, noFigure ? MovementMath.DASH : (row.thenPrice() == null
				? MovementMath.DASH : (hide ? AmountMask.AMOUNT : MovementMath.formatExact(row.thenPrice())) + " gp")
				+ "&nbsp; (" + stampedText(row, w, thenDay, thenSeconds, live) + ")", null);
		}

		cell(sb, L_HAVE, AmountMask.quantity(hide, MovementMath.formatExact(row.quantity())) + "&nbsp; =&nbsp; "
			+ (row.unitPrice() == null ? MovementMath.DASH
			: (hide ? AmountMask.AMOUNT : MovementMath.formatExact(row.holdingValue())) + " gp"), null);

		if (!alch) {
			// The one coloured figure in the block, in the row's own green or red - the FULL colour, not the
			// quiet one its face uses (AL), because here it has nothing beside it to compete with.
			cell(sb, L_CHANGE + w.label(), row.hasMovement()
				? (hide ? AmountMask.SHORT : signedExact(row.deltaGp())) + " each&nbsp; "
				+ MovementMath.formatPct(row.deltaPct(), signSource(row))
				: MovementMath.DASH, row.hasMovement() ? textChangeColor(row) : null);
		}
		sb.append("</table>");

		List<String> notes = new ArrayList<>(4);
		addNote(notes, alch ? ALCH_NOTE : partsLine(row));
		addNote(notes, view.countInventory() || view.countGrandExchange() || row.pouchQuantity() > 0 ? splitLine(row, hide) : "");
		// Contract 1.2.0, L5: what the live figure was made of, in one sentence about both sides, and the last print of each.
		if (graded != null) {
			addNote(notes, provenance(graded, w, hide));
			addNote(notes, lastPrints(graded, hide));
		}
		for (int i = 0; i < notes.size(); i++) {
			note(sb, notes.get(i), i == 0);
		}
		return sb.append("</div></html>").toString();
	}

	/**
	 * One labelled line; {@code colour} paints the value, null leaves it the block's own grey.
	 *
	 * <p>The label cell is {@code nowrap} (contract 1.1.2): a value too wide for its column - "1,621,000,000 gp (07 Sep
	 * 21:32 UTC)" since the "Was" line names the table's time - used to make Swing's table squeeze the LABEL column,
	 * wrapping "Worth now", "You have" and "Change 1d" onto two lines each, three lines taller for one long figure. With
	 * the labels held whole the value wraps instead, the time as one piece ({@code &nbsp;} inside it): one line, and
	 * only on a row whose figure is that wide.
	 */
	private static void cell(StringBuilder sb, String label, String value, @Nullable Color colour) {
		sb.append("<tr><td nowrap>").append(Widgets.escapeHtml(label)).append("&nbsp;&nbsp;</td><td>");
		if (colour != null) {
			sb.append("<font color='#").append(String.format("%06X", colour.getRGB() & 0xFFFFFF)).append("'>")
				.append(value).append("</font>");
		} else {
			sb.append(value);
		}
		sb.append("</td></tr>");
	}

	/** Adds a note if it says anything at all. */
	private static void addNote(List<String> notes, String text) {
		if (!text.isEmpty()) {
			notes.add(text);
		}
	}

	/**
	 * One note under the table.
	 *
	 * <p>The FIRST takes no break of its own: {@code </table>} has already ended the line, and a {@code <br>} on
	 * top of that opened a blank line the width of the cell between the figures and their note.
	 */
	private static void note(StringBuilder sb, String text, boolean first) {
		sb.append(first ? "" : "<br>").append(Widgets.escapeHtml(text));
	}

	/** What a row with no figure says on 1d (contract 1.2.0, L5): nothing to compare, so the guide price stands. */
	static final String PROVENANCE_NONE = "No trades in the last 24 hours or yesterday; valued at the guide price.";
	/** The 1d fallback's opening (L5): nothing traded in the last 24 hours, so the figure is yesterday's own move. */
	static final String PROVENANCE_YDAY = "No trades in the last 24 hours; this is yesterday's move";
	/** What a side with no print in the last 24 hours is told as ("no sells in the last 24 hours"). */
	private static final String LAST_24_HOURS = "in the last 24 hours";
	/** The sentence that closes a two-sided figure whose sides moved together (L3's ten points). */
	static final String SIDES_AGREE = "Both sides agree.";
	/** ...and the one that closes a figure whose sides moved apart. */
	static final String SIDES_DISAGREE = "The sides disagree, so the move is uncertain.";
	/** The spread clause's opening (the row says "spread 30%" and this explains it): "The buy and sell prices are 30% apart." */
	private static final String SPREAD_OPENING = "The buy and sell prices are ";
	/** ...and its close, after the whole percentage. */
	private static final String SPREAD_CLOSING = "% apart.";

	/**
	 * The open block's one sentence about HOW the figure was made (contract 1.2.0, L5), from the graded move's sides:
	 *
	 * <pre>
	 * Buyers paid 1,338 in the last 24 hours vs 2,280 on average yesterday (-41.3%); sellers got 1,250 vs 2,176 (-42.5%). Both sides agree.
	 * Buyers paid 1,338 in the last 24 hours vs 2,280 on average yesterday (-41.3%); sellers got 1,250 vs 2,176 (+3.0%). The sides disagree, so the move is uncertain.
	 * Buyers paid 1,338 in the last 24 hours vs 2,280 on average yesterday (-41.3%); sellers got 1,000 vs 2,176 (-54.0%). Both sides agree. The buy and sell prices are 30% apart.
	 * Buyers paid 1,338 in the last 24 hours vs 2,280 on average yesterday (-41.3%); no sells in the last 24 hours.
	 * No trades in the last 24 hours; this is yesterday's move (06 Oct vs 05 Oct).
	 * No trades in the last 24 hours or yesterday; valued at the guide price.
	 * </pre>
	 *
	 * <p>A measured figure compares each side's median of the last 24 hours' trades with that side's average on the
	 * window's day; the day is "yesterday" on 1d and its date ("on 30 Sep") on every longer window. A side with nothing in
	 * the last 24 hours says so ("no sells in the last 24 hours" - and the row is priced at the other side alone) and a
	 * side with no average to compare with says that instead. The percentages are
	 * {@link MovementMath#formatPct} as the rest of the plugin prints one. While the amounts are hidden every price is
	 * the mask, as the block's own figures are ({@link AmountMask}): the item's price times the quantity the mask hides
	 * is the stack, and a sentence that printed it would undo the block's own masking.
	 *
	 * <p>A row whose word is the spread word ("spread 30%", {@link GradeWords#isSpread}) adds one clause at the end of a
	 * two-sided figure's sentence, "The buy and sell prices are 30% apart." - what the number on the face means. It is
	 * {@link GradedMove#spreadPercent}, the current pair's gap as a whole percentage of its middle - a percentage, so the
	 * mask leaves it - and it is left out when the figure carries none (a pair is only a spread when both of its prints are
	 * from the last 24 hours, and the plain "spread" of a price outside the anchor's range has no pair to measure).
	 *
	 * @param graded the row's graded move
	 * @param window the window on screen; null reads as 1d
	 * @param hide   whether the amounts are hidden
	 */
	public static String provenance(GradedMove graded, @Nullable MovementWindow window, boolean hide) {
		MovementWindow w = window == null ? MovementWindow.DEFAULT : window;
		final boolean oneDay = w == MovementWindow.D1;
		if (!graded.hasFigure()) {
			if (graded.word().isEmpty()) { return ""; }
			return oneDay ? PROVENANCE_NONE
				: "No trades to compare with over " + w.label() + ", so there is no figure for it.";
		}
		LocalDate thenDay = graded.thenDay();
		if (graded.fallback()) {
			return (oneDay ? PROVENANCE_YDAY : "No trades in the last 24 hours; this is the move up to yesterday") + " ("
				+ MovementMath.formatDay(graded.nowDay()) + " vs " + MovementMath.formatDay(thenDay) + ").";
		}
		boolean yesterday = oneDay && thenDay != null && graded.nowDay() != null
			&& thenDay.equals(graded.nowDay().minusDays(1L));
		String dayName = yesterday ? "yesterday" : thenDay == null ? "that day" : "on " + MovementMath.formatDay(thenDay);
		GradedMove.Side buy = graded.buy();
		GradedMove.Side sell = graded.sell();
		boolean buyToday = buy.now() != null;
		boolean sellToday = sell.now() != null;
		if (!buyToday && !sellToday) {
			// A figure with no side of its own: an untradeable's, summed from its parts' (GradeMath.combineParts). The parts
			// line says what it is made of and it has no prints to tell, so no sentence (it used to throw here, 1.2.0).
			return "";
		}
		StringBuilder sb = new StringBuilder(160);
		if (buyToday && sellToday) {
			sb.append(sideClause("Buyers paid", buy, dayName, true, hide)).append("; ")
				.append(sideClause("sellers got", sell, dayName, false, hide)).append('.');
			if (buy.move() != null && sell.move() != null) {
				sb.append(' ').append(graded.sidesAgree() ? SIDES_AGREE : SIDES_DISAGREE);
			}
			sb.append(spreadClause(graded));
		} else if (buyToday) {
			sb.append(sideClause("Buyers paid", buy, dayName, true, hide)).append("; no sells ").append(LAST_24_HOURS)
				.append('.');
		} else {
			sb.append(sideClause("Sellers got", sell, dayName, true, hide)).append("; no buys ").append(LAST_24_HOURS)
				.append('.');
		}
		return sb.toString();
	}

	/**
	 * The spread clause of {@link #provenance}: " The buy and sell prices are 30% apart." (with its leading space) for a
	 * row whose word is the spread word and whose figure carries the pair's spread, or "" for any other row and for one
	 * whose pair is no current spread.
	 */
	private static String spreadClause(GradedMove graded) {
		if (!GradeWords.isSpread(graded.word())) { return ""; }
		Long pct = graded.spreadPercent();
		return pct == null ? "" : " " + SPREAD_OPENING + pct + SPREAD_CLOSING;
	}

	/**
	 * One side of {@link #provenance}: "Buyers paid 1,338 in the last 24 hours vs 2,280 on average yesterday (-41.3%)", or -
	 * as the second clause, where "in the last 24 hours" and "on average yesterday" were said a moment ago - "sellers got
	 * 1,250 vs 2,176 (-42.5%)". A side with a price and no average to set it against says "(no average for yesterday)".
	 */
	private static String sideClause(String who, GradedMove.Side side, String dayName, boolean full, boolean hide) {
		String now = AmountMask.amount(hide, MovementMath.formatExact(side.now()));
		if (side.then() == null || side.move() == null) {
			return who + " " + now + (full ? " " + LAST_24_HOURS : "") + " (no average for " + dayName + ")";
		}
		String then = AmountMask.amount(hide, MovementMath.formatExact(side.then()));
		return who + " " + now + (full ? " " + LAST_24_HOURS : "") + " vs " + then
			+ (full ? " on average " + dayName : "") + " (" + MovementMath.formatPct(side.move() * 100.0d) + ")";
	}

	/**
	 * The open block's last line for a graded row (contract 1.2.0, L5): the last print of each side with its time -
	 * "Last bought 1,338 at 13:40 UTC; last sold 1,250 at 14:02 UTC." - in UTC like every date beside it, with the date as
	 * well when the print is not from the figure's own day. A side with no print is left out and a row with none at all
	 * adds no line. Prices are the mask while the amounts are hidden.
	 */
	static String lastPrints(GradedMove graded, boolean hide) {
		List<String> parts = new ArrayList<>(2);
		addLast(parts, "last bought", graded.buy(), graded, hide);
		addLast(parts, "last sold", graded.sell(), graded, hide);
		if (parts.isEmpty()) { return ""; }
		String joined = String.join("; ", parts);
		return Character.toUpperCase(joined.charAt(0)) + joined.substring(1) + ".";
	}

	private static void addLast(List<String> parts, String what, GradedMove.Side side, GradedMove graded, boolean hide) {
		if (side.last() == null || side.lastSeconds() <= 0L) { return; }
		// The print's own UTC day against "today": the figure's day when measured, the day after it for a fallback (whose
		// "now" is yesterday), unknown for a row with no figure - which prints the date.
		LocalDate today = graded.nowDay() == null ? null
			: graded.fallback() ? graded.nowDay().plusDays(1L) : graded.nowDay();
		boolean sameDay = today != null && today.equals(RevisionRef.dayOf(side.lastSeconds()));
		parts.add(what + " " + AmountMask.amount(hide, MovementMath.formatExact(side.last())) + " at "
			+ (sameDay ? MovementMath.formatUtcClock(side.lastSeconds()) : MovementMath.formatTableTime(side.lastSeconds())));
	}

	/**
	 * Opens or closes the cell (AI): the detail block appears under the face, and the row asks its column for
	 * the height that now needs.
	 *
	 * <p>The height is MEASURED rather than guessed, because the text is a different number of lines on every
	 * row - an alch row has three, a live parts row with a split line has eight - and a guessed constant would
	 * clip the long ones and leave a gap under the short ones. {@code DynamicGridLayout}, which
	 * {@code Widgets.column} gives the rows column, hands every child its preferred height, so re-pinning this
	 * row and revalidating the column is all that moving the rows below it takes.
	 *
	 * <p><b>The first opening also WRITES the block</b> (addendum AS), and it has to happen here and in this
	 * order: the text first, then the measurement. Measured first, an unwritten block asks only for the air above
	 * it, so the cell would open a few px tall with the whole description clipped away. Written here rather than
	 * in the click handler because the constructor calls this too: a row rebuilt from a seam that says it is open
	 * must come back open WITH its text.
	 */
	private void applyExpansion() {
		boolean open = expanded();
		setHovered(hovered);
		// A collapsed row forgets its measure.
		if (!open && chartBlock != null) { chartBlock.clear(); }
		boolean charting = open && chart != null && !chartFailed;
		if (charting && chartBlock == null) {
			openChart();
			// A cached answer that was no chart has already put the text block up through a nested call.
			charting = !chartFailed;
		}
		if (open && !charting && !detailBuilt) {
			// AK's rule, which is why this cannot run before the face is built: the name is repeated above the
			// table only when the face had to CUT it, and that is read off the label the face drew.
			boolean showName = !row.name().equals(nameLabel.getText());
			detailLabel.setText(hide ? maskedDetail(row, window, thenDay, thenSeconds, view, showName)
				: detail(row, window, thenDay, thenSeconds, view, showName));
			detailBuilt = true;
		}
		detailLabel.setVisible(open && !charting);
		if (chartBlock != null) {
			chartBlock.setVisible(charting);
		}
		Widgets.fixed(this, ROW_WIDTH,
			charting ? closedHeight + chartBlock.getPreferredSize().height : open ? closedHeight + detailHeight() : closedHeight);
		revalidate();
		repaint();
		Container parent = getParent();
		if (parent != null) {
			parent.revalidate();
			parent.repaint();
		}
	}

	/**
	 * Gives the row the source of its item's price chart (release 1.3.0): an open row of an item the wiki has a history for
	 * then shows {@link RowChartBlock} in place of the text block. A row never given one, and any row with nothing to chart,
	 * is the row as it was before the chart existed.
	 */
	void setHistory(PriceHistoryClient source) {
		history = source;
		chart = chartTarget(row);
		if (expanded()) { applyExpansion(); }
	}

	/** Gives the row the "Get reference price from" entry (1.4.0), which its menu has only while the list is offered. */
	void setReferences(ReferenceMenu references) {
		menu.addPopupMenuListener(new PopupMenuListener() {
			@Override
			public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
				if (references.offered()) {
					menu.add(references);
				} else {
					menu.remove(references);
				}
			}

			@Override
			public void popupMenuWillBecomeInvisible(PopupMenuEvent e) { }

			@Override
			public void popupMenuCanceled(PopupMenuEvent e) { }
		});
	}

	/** The hover colour and the click on {@code c}, and the row's right-click menu over it. */
	private void wire(JComponent c) {
		c.setInheritsPopupMenu(true);
		c.addMouseListener(pointer);
	}

	/** Whether {@code source} is the chart block or inside it: a click there never closes the row. */
	private boolean inChart(Object source) {
		return chartBlock != null && source instanceof Component && SwingUtilities.isDescendingFrom((Component) source, chartBlock);
	}

	/** The most kinds of part a row may chart the sum of: one request a part, so one click stays a handful of requests. */
	static final int MAX_CHART_PARTS = 4;

	/**
	 * What to chart for {@code row}: {id, num, den} a line, or null. A tradeable row charts its own item; a row valued as
	 * its parts charts the SUM of them (the user, 2026-12-10), each part's price times its count per item (the bond's nine
	 * tenths is 9 over 10), up to {@link #MAX_CHART_PARTS} kinds; everything else - alch-only, coins, more kinds of part
	 * than that - has nothing to chart.
	 */
	@Nullable
	private static long[][] chartTarget(MovementRow row) {
		if (row.unitPrice() == null) { return null; }
		MovementRow.PriceSource source = row.source();
		if (source == MovementRow.PriceSource.GUIDE || source == MovementRow.PriceSource.LIVE) {
			return row.id() > 0 ? new long[][]{{row.id(), 1L, 1L}} : null;
		}
		List<BankItem.Part> parts = row.parts();
		if (source != MovementRow.PriceSource.PARTS || parts == null || parts.isEmpty() || parts.size() > MAX_CHART_PARTS) {
			return null;
		}
		long[][] out = new long[parts.size()][];
		for (int i = 0; i < out.length; i++) {
			BankItem.Part part = parts.get(i);
			if (part == null || part.id <= 0 || part.quantity == 0L) { return null; }
			out[i] = new long[]{part.id, part.quantity, Math.max(1L, part.per)};
		}
		return out;
	}

	/** The first opening of a chart row: the block is built, put under the face and asked for its prices. */
	private void openChart() {
		PriceHistoryRange picked = history.picked.get(row.id());
		PriceHistoryRange start = picked == null ? PriceHistoryRange.D30 : picked;
		chartBlock = new RowChartBlock(row, hide, view, start, r -> {
			history.picked.put(row.id(), r);
			load(r);
		}, () -> setComponentPopupMenu(chartBlock.pinned() ? null : menu));
		add(chartBlock, BorderLayout.SOUTH);
		wire(chartBlock);
		List<JComponent> inside = new ArrayList<>(8);
		collect(chartBlock, inside);
		for (JComponent c : inside) {
			wire(c);
		}
		load(start);
	}

	/**
	 * Asks for {@code range}'s prices - one request a part - and draws their sum when the last has come; an older answer
	 * is dropped, and one part that could not be had leaves the row its text block.
	 */
	private void load(PriceHistoryRange range) {
		int ticket = ++loadTicket;
		chartBlock.show(range, null, 0L);
		PriceSeries[] got = new PriceSeries[chart.length];
		int[] left = {chart.length};
		for (int k = 0; k < chart.length; k++) {
			long[] part = chart[k];
			int at = k;
			history.load((int) part[0], range.step, one -> {
				got[at] = one == null ? null : one.scaled(part[1], part[2]);
				if (--left[0] > 0 || ticket != loadTicket) { return; }
				PriceSeries whole = got[0];
				for (int i = 1; i < got.length && whole != null; i++) {
					whole = got[i] == null ? null : whole.plus(got[i]);
				}
				// A picked price takes ingredients away (1.4.0): a time they outweigh the product is no price.
				if (whole != null) { whole = whole.positive(); }
				if (whole == null || whole.size() < 2) {
					chartFailed = true;
					applyExpansion();
				} else {
					long end = Math.max(whole.t[whole.size() - 1], history.seconds() - range.days * 10_800L);
					chartBlock.show(range, whole.cut(end, range.days), end);
				}
			});
		}
	}

	/**
	 * What the detail block asks for at the cell's width, in px, including the air above it. Only worth asking
	 * once the block is written (addendum AS): an unwritten one answers the air alone.
	 */
	private int detailHeight() { return detailLabel.getPreferredSize().height; }

	/** True while this row is open, its detail block showing under the face (AI); the seam's answer, read afresh. */
	public boolean expanded() { return expansion.isExpanded(row.id()); }

	/**
	 * The click (AG, rebuilt by AI): the cell open, or shut again.
	 *
	 * <p>Until AI this swapped one tooltip for another and had to hand {@link javax.swing.ToolTipManager} a
	 * synthetic move to make Swing reconsider what was under the pointer. There is no tooltip to reconsider
	 * now - the description is a block inside the cell - so the click simply records the new state and lets
	 * {@link #applyExpansion()} resize the row, writing the block's text first if this is its first opening
	 * (addendum AS).
	 *
	 * @param source where the click landed; kept because every child of the row reports the click, and a
	 *               future affordance would want to know which part of the cell was pressed
	 * @param at     the click itself
	 */
	void toggleExpanded(JComponent source, MouseEvent at) {
		expansion.setExpanded(row.id(), !expanded());
		applyExpansion();
	}

	/** A row's own state, for every caller that hands over no {@link Expansion} - see that interface. */
	private static final class OwnExpansion implements Expansion {
		private boolean expanded;

		@Override
		public boolean isExpanded(int itemId) { return expanded; }

		@Override
		public void setExpanded(int itemId, boolean expanded) { this.expanded = expanded; }
	}

	/** Every component under the row, so the tooltip, the popup and the hover reach all of them (playbook 7.5). */
	private List<JComponent> children() {
		List<JComponent> out = new ArrayList<>(12);
		collect(this, out);
		return out;
	}

	private static void collect(Container c, List<JComponent> into) {
		for (Component child : c.getComponents()) {
			if (child instanceof JComponent) {
				into.add((JComponent) child);
			}
			if (child instanceof Container) {
				collect((Container) child, into);
			}
		}
	}

	private static JPanel transparent(LayoutManager layout) {
		JPanel p = new JPanel(layout);
		p.setOpaque(false);
		return p;
	}

	/**
	 * Line 3, the ITEM line: the working behind line 2's stack value on the left - "7 x 4,618" - and what ONE
	 * item moved on the right, in the same {@link Fit#gpColumn} the stack's figure above it stands in.
	 *
	 * <p>It repeats the SHAPE of line 2 on every row, so the list has one format throughout and the two gp
	 * figures are always in one column. That is what the empty spacer of {@link Fit#rightBlock} on the far right is
	 * for: without it {@link BorderLayout} would push the gp figure out to the edge of the block and it would no
	 * longer sit under the stack's.
	 *
	 * <p>Neither label is kept in a field, because nothing reads line 3 after it is built - it never changes,
	 * and a row is thrown away and rebuilt on every publish. The line is {@link Fit#line3} tall on every row, whatever it
	 * prints, so a list never has two heights.
	 *
	 * @param row        the row being drawn; a stack of ONE prints its working but no gp figure (Q4.7)
	 * @param fit        the sizes the player chose, measured
	 * @param brightness how bright the gp figure is ({@link ChangeText#brightness()})
	 */
	private static JPanel itemLine(MovementRow row, boolean hide, Fit fit, int brightness) {
		JLabel workingLabel = Widgets.label("", SMALL_FONT, ColorScheme.LIGHT_GRAY_COLOR);
		// Q4.7: a stack of one IS the item, so its move is already printed on the line above. The working still
		// shows ("1 x 10.7k", so every row reads the same way), but the figure beside it does not repeat itself
		// - the user, on a render that did: "if there's only 1 item then only show the Total rows gp move".
		String gpText = AmountMask.change(hide, row.quantity() > 1 ? itemGp(row) : "");
		String word = slotWord(row);
		// Fitted, like line 2's price, since addendum AP gave the picture back its 4 px: the widest working a
		// real bank makes ("9,999 x 9,999", 66 px) fills the room the two columns leave at Normal EXACTLY, and an
		// unfitted WEST label one character wider would be painted under the gp figure rather than cut. The
		// hover setFitted hangs on a cut label is taken off again by clearHovers(), with every other one.
		// 1.1.0 part E: the whole working is a quantity - how many, at what price - so while the amounts are hidden the
		// line is the quantity's mask and nothing else.
		// Release 1.2.1: the working also takes the room nothing is drawn in - the gp column when this line prints no gp
		// figure, and the slot under the percentage too when it prints no word - so a bigger percentage no longer cuts
		// "1 x 14.9m" to "1 x 14..." (the user, 2026-10-25). A line that prints a figure keeps its columns.
		int room = !gpText.isEmpty() ? TEXT_WIDTH - fit.gpColumn - fit.rightBlock
			: !word.isEmpty() ? TEXT_WIDTH - fit.rightBlock - FIGURE_GAP : TEXT_WIDTH;
		Widgets.setFitted(workingLabel,
			AmountMask.quantity(hide, MovementMath.formatGp(row.quantity()) + " " + TIMES + " " + unitText(row)), room);
		JLabel itemGpLabel = Widgets.label(gpText, fit.gpFont, quietChangeColor(row, brightness));
		itemGpLabel.setHorizontalAlignment(SwingConstants.RIGHT);
		itemGpLabel.setBorder(new EmptyBorder(0, 0, 0, FIGURE_GAP));
		Widgets.fixed(itemGpLabel, fit.gpColumn, itemGpLabel.getPreferredSize().height);
		JPanel figures = transparent(new BorderLayout(0, 0));
		if (!gpText.isEmpty()) {
			figures.add(itemGpLabel, BorderLayout.WEST);
		}
		// The slot under the percentage (contract 1.2.0, L5). A solid row, an ungraded row and an alch row leave it empty -
		// 1 px tall, because it is holding a width open and a taller spacer would fight line 3's own height - which is
		// what keeps every row of a guide-only list byte for byte what it was. A soft or a none row prints its word there.
		// A line with neither a gp figure nor a word holds nothing open: its working has the whole width.
		if (word.isEmpty()) {
			if (!gpText.isEmpty()) {
				figures.add(Widgets.fixed(transparent(new BorderLayout(0, 0)), fit.rightBlock, 1), BorderLayout.EAST);
			}
		} else {
			// SMALL_FONT in the working's own grey, right-aligned under the percentage's right edge; the longest words step down
			// to 10 px to stay whole (wordFont), and the fit is a safety net that never cuts one today - the tests measure
			// every word the grade can say against the slot.
			JLabel wordLabel = Widgets.label("", SMALL_FONT, ColorScheme.LIGHT_GRAY_COLOR);
			wordLabel.setHorizontalAlignment(SwingConstants.RIGHT);
			wordLabel.setFont(wordFont(wordLabel, word, fit.rightBlock));
			sitOnTheWorkingsBaseline(wordLabel, fit.line3);
			Widgets.setFitted(wordLabel, word, fit.rightBlock);
			Widgets.fixed(wordLabel, fit.rightBlock, wordLabel.getPreferredSize().height);
			figures.add(wordLabel, BorderLayout.EAST);
		}
		JPanel line = transparent(new BorderLayout(0, 0));
		line.add(workingLabel, BorderLayout.WEST);
		if (figures.getComponentCount() > 0) {
			line.add(figures, BorderLayout.EAST);
		}
		// The same height on every row: with a gp figure taller than the working (Large, Largest) a row that prints none
		// would otherwise be a line shorter, and line 2 above it a line lower.
		return Widgets.fixed(line, TEXT_WIDTH, fit.line3);
	}

	/**
	 * Puts the grade word of line 3 on the baseline of the working beside it ("5 x 4,618", {@link #SMALL_FONT}). A label
	 * centres its text vertically in the cell it is stretched to, which is the line's whole height, so a word stepped down
	 * to 10 or 9 px by {@link #wordFont} sat a pixel or two ABOVE the working's baseline - its own height is smaller, the
	 * centre is the same. The word is top-aligned instead, with an inset that puts its baseline exactly where the working's
	 * is: the working is centred in a line {@code lineHeight} tall - Swing puts its top at half the line's height less half its own,
	 * each rounded down - so its baseline is that plus its ascent, and the word's ascent comes off that. The line is as tall as the working at Normal (and when the gp
	 * figure is Small), where this is the old bottom-aligned lift of the difference between what the two faces leave BELOW
	 * the baseline - the descent plus the leading, {@code height - ascent}: at 9 px this platform's face has a leading of 1
	 * that sits under the baseline, so the descent alone would leave the word a pixel high - to the pixel; it is taller
	 * when the gp figure is Large or Largest, where the working sits lower in it and the word must follow. It is the
	 * {@link #alignBaselines} idiom, measured from {@link FontMetrics} at build time.
	 */
	private static void sitOnTheWorkingsBaseline(JLabel wordLabel, int lineHeight) {
		wordLabel.setVerticalAlignment(SwingConstants.TOP);
		FontMetrics working = wordLabel.getFontMetrics(SMALL_FONT);
		FontMetrics word = wordLabel.getFontMetrics(wordLabel.getFont());
		int top = lineHeight / 2 - working.getHeight() / 2 + working.getAscent() - word.getAscent();
		if (top > 0) {
			wordLabel.setBorder(new EmptyBorder(top, 0, 0, 0));
		}
	}

	/**
	 * Puts every label of line 2 on ONE baseline: each is bottom-aligned in its (full-height) cell and given a
	 * bottom inset of the difference between the deepest descent on the line and its own. The numbers come from
	 * {@link FontMetrics} at build time rather than from the addendum's table, because {@code Font.DIALOG} maps
	 * to a different face on every platform and a constant measured here would drift on the user's machine.
	 */
	private static void alignBaselines(JLabel... labels) {
		int deepest = 0;
		for (JLabel label : labels) {
			deepest = Math.max(deepest, label.getFontMetrics(label.getFont()).getDescent());
		}
		for (JLabel label : labels) {
			label.setVerticalAlignment(SwingConstants.BOTTOM);
			int lift = deepest - label.getFontMetrics(label.getFont()).getDescent();
			if (lift <= 0) { continue; }
			Insets was = label.getBorder() == null
				? new Insets(0, 0, 0, 0) : label.getBorder().getBorderInsets(label);
			label.setBorder(new EmptyBorder(was.top, was.left, was.bottom + lift, was.right));
		}
	}

	// ---------------------------------------------------------------- texts (pure, for the tests)

	/**
	 * What line 2 opens with: the whole holding's value in stack style ("32.3k"), or {@link MovementMath#DASH}
	 * without a price.
	 *
	 * <p>The dash is asked of the UNIT price and not of the holding, because {@link MovementRow#holdingValue()}
	 * is 0 on an unpriced row and a "0" there would claim the stack is worthless rather than unpriced.
	 */
	private static String stackText(MovementRow row) {
		return row.unitPrice() == null ? MovementMath.DASH : MovementMath.formatGp(row.holdingValue());
	}

	/**
	 * The right half of line 3's working: what ONE of them costs, in the same stack style as the stack's value
	 * above it ("32.3k") so the two figures on the row are read on the same scale. Same dash rule as
	 * {@link #stackText}.
	 */
	private static String unitText(MovementRow row) {
		return row.unitPrice() == null ? MovementMath.DASH : MovementMath.formatGp(row.unitPrice());
	}

	/**
	 * A signed gp move narrow enough for {@link Fit#gpColumn} - and that is the whole reason it exists.
	 *
	 * <p><b>It is compact in the thousands where the rest of the panel is not:</b> "+3.4k" where the sidebar
	 * printed "+3,432". {@link MovementMath#formatDelta} keeps four digits and a comma between 1,000 and 9,999,
	 * which wants about 48 px at 10 px - and 48 plus a {@link Fit#pctColumn} does not fit in
	 * {@link #TEXT_WIDTH} beside a price. So this is a deliberate trade: ONE step of precision on the face,
	 * bought to keep the percentage at the size the user asked for. It is a real loss and it is the only
	 * rounding on the row that the exact figure does not appear anywhere beside - the block the cell opens is
	 * where "+3,432" still lives.
	 *
	 * <p>Nothing else rounds: under 1,000 and at 10,000 and up, {@link MovementMath#formatGp} already fits.
	 * Tenths are rounded half-up on the absolute value, so the sign never decides which way a figure goes.
	 */
	static String signedGp(long d) {
		long a = Math.abs(d);
		final String sign = d > 0 ? "+" : d < 0 ? "-" : "";
		if (a >= 1000L && a < 10_000L) {
			final long tenths = (a + 50L) / 100L;
			return sign + (tenths / 10L) + "." + (tenths % 10L) + "k";
		}
		return sign + MovementMath.formatGp(a);
	}

	/**
	 * Line 2's gp figure: what the whole HOLDING moved. "" on a row with nothing to say - no baseline, an
	 * untradeable one, or a price that did not move at all - because the percentage beside it is already
	 * printing the dash, the tag or "0.0%", and a row that says "0" three times says nothing three times.
	 *
	 * <p>That blank-zero rule came from {@code gpText}, the figure addendum N drew here, and outlived it
	 * (addendum N, addendum AL, addendum AO): it costs the column nothing, because {@link Fit#gpColumn} is a fixed
	 * box that an empty label holds open exactly as a filled one does. A flat stack is flat per item too
	 * ({@code holdingDeltaGp} is {@code deltaGp} times a quantity of at least one), so both lines blank together
	 * and the item's figure is never left standing alone under a gap.
	 */
	private static String stackGp(MovementRow row) {
		long stack = row.hasMovement() ? row.holdingDeltaGp() : 0L;
		return stack == 0L ? "" : signedGp(stack);
	}

	/**
	 * Line 3's gp figure: what ONE item moved, the per-item reading the user asked to stop having to work out.
	 * "" on a row with no movement, and on a row whose move is not known per item.
	 *
	 * <p>A stack of one prints nothing here, but that rule is the CALLER's ({@link #itemLine}, Q4.7) and not
	 * this method's: the figure itself is perfectly well defined at a quantity of one, it is just the same
	 * number as the line above.
	 */
	private static String itemGp(MovementRow row) {
		Long gp = row.hasMovement() ? row.deltaGp() : null;
		return gp == null || gp == 0L ? "" : signedGp(gp);
	}

	/*
	 * DELETED by addendum AO, with the config key that was their whole reason to exist:
	 *
	 *   priceText(row) / priceText(row, options) - the price figure line 2 opened with before the Q4 format,
	 *   the price of ONE or the value of the whole stack depending on holdingOnRows;
	 *   gpText(row) / gpText(row, options)       - the gp figure beside the percentage, the same choice again;
	 *   quantityText(row)                        - the "x12" stack tag line 2 carried before the Q4 format;
	 *   holding(options)                         - the predicate the two pairs asked which reading to answer.
	 *
	 * The Q4 format stopped drawing every one of them: the face prints the stack on line 2 (stackText, stackGp)
	 * and one item on line 3 (unitText, itemGp), so it makes no choice and needs no tag. They were kept after
	 * that only because holdingOnRows was a stored key that nobody had retired, and AO1 retires it - so what
	 * they expressed no longer exists anywhere in the plugin, and keeping them would leave five public methods
	 * describing a switch a reader cannot find.
	 */

	/**
	 * The percentage ("+1.8%", "-0.0%"), or one dash when the row has no baseline - the outermost figure on
	 * line 2 and the row's boldest. Signed by the gp figure and not by itself (L2), so a fall too small to
	 * survive truncation still shows its minus. Compact from a hundred percent up ("+157%", "+12k%" - addendum
	 * AT), because "+100.0%" is 4 px wider than the column and was cut to "+100..."; the open block keeps the
	 * exact figure.
	 *
	 * <p>Addendum N moved the gp half of the old "+12.3k +0.8%" out of here into its own label, so the two
	 * figures are sized separately - {@link ChangeSize#pctPx} bold against {@link ChangeSize#gpPx} plain, a gap the Q4 format
	 * widened - and since addendum AL they no longer share a colour either
	 * ({@link #quietChangeColor(MovementRow, int)}).
	 */
	public static String changeText(MovementRow row) {
		if (!row.hasMovement()) { return MovementMath.DASH; }
		return MovementMath.formatPctCompact(row.deltaPct(), signSource(row));
	}

	/** The largest of {@link #WORD_FONTS} that holds {@code word} whole in the slot, the smallest when none does. */
	private static Font wordFont(JLabel label, String word, int slot) {
		for (Font face : WORD_FONTS) {
			if (label.getFontMetrics(face).stringWidth(word) <= slot) { return face; }
		}
		return WORD_FONTS[WORD_FONTS.length - 1];
	}

	/**
	 * The word line 3 prints in the free slot under the percentage (contract 1.2.0, L5): the grade's word
	 * ({@link GradedMove#word()}) for a SOFT row ("low vol 3", "spread 55%", "last 1d ago") and "no trades" for a row with no
	 * figure, "" for everything else - a SOLID figure, a row nothing graded (live prices off, no usable snapshot) and an
	 * alch row - which is the slot left empty, exactly as before 1.2.0. Never null.
	 */
	static String slotWord(MovementRow row) {
		GradedMove graded = row.graded();
		return graded == null || graded.grade() == Grade.SOLID || isAlch(row) ? "" : graded.word();
	}

	/**
	 * Where the percentage, its colour and the rail take their sign from, as the long {@link MovementMath#formatPct} and
	 * the colour rule read it: the gp change for a row nothing graded (L2 - a fall too small to survive truncation
	 * still reads "-0.0%"), and the sign of the MOVE for a graded row with a figure (contract 1.2.0). The graded row's gp
	 * change is {@code round(thenMark x move)} per item, so a cheap item's small move rounds to 0 gp while the move is
	 * not zero, and a sign taken from the gp read "0.4%" in grey on a row that had risen. Null without a move.
	 */
	@Nullable
	private static Long signSource(MovementRow row) {
		GradedMove graded = row.graded();
		if (graded != null && graded.hasFigure() && graded.move() != null) {
			double move = graded.move();
			return move > 0.0d ? 1L : move < 0.0d ? -1L : 0L;
		}
		return row.deltaGp();
	}

	/**
	 * Whether this row is an untradeable stack listed at its High Alchemy value (Q5). The row's SOURCE says so -
	 * {@link MovementRow.PriceSource#ALCH} - and nothing else does: an untradeable row has no baseline and no
	 * move, but so does a brand-new tradeable item the guide table has never priced, and the two must not draw
	 * the same.
	 */
	public static boolean isAlch(MovementRow row) { return row.source() == MovementRow.PriceSource.ALCH; }

	/**
	 * The one line a CARRIED row's open block adds (addendum Y, line Y3): "3 in bank, 1 in inventory, 1 worn, 2 in the Grand
	 * Exchange" - where the quantity of the merged row actually is. "" when the whole stack is in the bank; a part at zero is
	 * left out. While the amounts are HIDDEN (1.1.0 part E) each part's quantity reads its mask ({@link AmountMask#SHORT})
	 * and which parts there are, being words, stays.
	 */
	public static String splitLine(MovementRow row, boolean hide) {
		if (row.allInBank()) { return ""; }
		List<String> parts = new ArrayList<>(5);
		addWhere(parts, row.bankQuantity(), IN_BANK, hide);
		addWhere(parts, row.inventoryQuantity(), IN_INVENTORY, hide);
		addWhere(parts, row.wornQuantity(), WORN, hide);
		addWhere(parts, row.exchangeQuantity(), IN_EXCHANGE, hide);
		addWhere(parts, row.pouchQuantity(), IN_POUCH, hide);
		return String.join(", ", parts);
	}

	/** One non-zero part of {@link #splitLine}: "3 in bank". Nothing is added at zero (Y3). */
	private static void addWhere(List<String> parts, int quantity, String where, boolean hide) {
		if (quantity > 0) {
			parts.add(AmountMask.quantity(hide, MovementMath.formatExact(quantity)) + where);
		}
	}

	/**
	 * The one line a PARTS row's open block adds (R4): "Untradeable - valued as its parts: 3 x
	 * Crystal armour seed, Crystal shard". Each part is "&lt;n&gt; x &lt;name&gt;", the count left off at one
	 * because "1 x Black mask" is a quantity nobody asked about, and the parts joined with ", " in the order
	 * {@code ItemMapping} lists them.
	 *
	 * <p>Both halves are load-bearing, exactly as they are on an ALCH row's {@link #ALCH_NOTE}: that the
	 * item is untradeable at all, and WHICH tradeable thing the figure above it is the price of. Without the
	 * second half a Crystal body simply reads 16.7m and a reader has no way to tell that from a guide price - and
	 * the whole reason the row is worth 16.7m rather than 900k is the three seeds it reverts to.
	 *
	 * <p>"" when the row carries no parts, which is every row that is not a PARTS row, so a caller can ask blind.
	 * Plain text, not HTML: the names come from the game, so the caller escapes what it appends.
	 */
	public static String partsLine(MovementRow row) {
		List<BankItem.Part> parts = row.parts();
		if (parts == null || parts.isEmpty()) { return ""; }
		ReferencePrices.Option picked = ReferencePrices.shipped().picked(row);
		if (picked != null) { return "Price from " + picked.words; }
		if (parts.size() == 1 && parts.get(0) != null && parts.get(0).per > 1L) { return BOND_NOTE; }
		StringBuilder sb = new StringBuilder(64).append(PARTS_PREFIX);
		boolean first = true;
		for (BankItem.Part part : parts) {
			if (part == null) { continue; }
			if (!first) {
				sb.append(", ");
			}
			first = false;
			if (part.quantity > 1L) {
				sb.append(MovementMath.formatExact(part.quantity)).append(" x ");
			}
			sb.append(part.name == null ? "" : part.name);
		}
		return first ? "" : sb.toString();
	}

	/** Green for a rise, red for a fall, the dim grey for a dash or a zero move (contract C31, L2). */
	public static Color changeColor(MovementRow row) { return Widgets.move(signum(row), Widgets.Kind.MARK); }

	/**
	 * {@link #changeColor(MovementRow)} as the two FIGURES on line 2 are painted: the same green and the same
	 * grey, and {@link Widgets#MOVE_DOWN_TEXT} - the lifted red - for a fall.
	 *
	 * <p>Small red text on the card grey measures 3.63:1, under the 4.5:1 that 12 px and 14 px want, and beside a
	 * green at 10.9:1 a losing row reads visibly dimmer than a winning one. The lift is text-only, which is why it
	 * is a second method rather than a new value in {@link #changeColor}: the rail ({@link #railColor}) and the
	 * hero card's edge keep the constant, so the mark and the number still agree about the direction.
	 */
	public static Color textChangeColor(MovementRow row) { return Widgets.move(signum(row), Widgets.Kind.FIGURE); }

	/**
	 * The gp figure's colour since addendum AL: {@link #textChangeColor} pushed toward the row's background, so
	 * two figures on one line stop competing. Same sign rule, same source, so it can never disagree with the
	 * percentage beside it or with the rail. Since release 1.2.1 how far is the player's to choose:
	 * {@code brightness} is the percentage of the way from the card's own grey to the percentage's colour
	 * ({@link ChangeText#brightness()}, {@link Widgets#quietAt}), so 100 is the colour of the percentage beside the figure.
	 */
	public static Color quietChangeColor(MovementRow row, int brightness) {
		return Widgets.quietAt(signum(row), brightness);
	}

	/**
	 * The 3 px left rail (addendum N section 2 and section 3.4): the move's colour DARKENED for a mover, and
	 * the card's own grey - so the rail is invisible without changing the card's width - for a flat row, a row
	 * with no baseline and a row with no price. Movers only: a quiet day must look like one.
	 *
	 * <p>The same sign rule as {@link #changeColor(MovementRow)}, from the gp figure (L2), so the rail and the
	 * number can never disagree about the direction.
	 */
	public static Color railColor(MovementRow row) { return Widgets.move(signum(row), Widgets.Kind.EDGE); }

	/**
	 * Which way this row went, for {@link Widgets#move}: its gp change, with "no change" and "no baseline at
	 * all" both reading as flat - a row with nothing to compare is not a mover (contract C31).
	 */
	private static int signum(MovementRow row) {
		Long sign = signSource(row);
		return sign == null ? 0 : Long.signum(sign);
	}

	/**
	 * Which rows are showing the long hover, remembered somewhere that OUTLIVES a row (addendum AG).
	 *
	 * <p>It has to live outside, because a {@link MovementRowPanel} is not long-lived: every publish -
	 * a refresh, a bank opening, the half-hourly recheck - runs {@code rowsColumn.removeAll()} and builds the
	 * page again from new instances. A flag held in the row would therefore clear itself while the user was
	 * reading, with nothing on screen to explain why. Keyed by ITEM ID rather than by list position so it
	 * survives a re-sort and a change of price band as well.
	 *
	 * <p>The panel owns the one instance; a test can hand over its own and read what a click recorded.
	 */
	public interface Expansion {
		/** True while this item's row should carry the long hover. */
		boolean isExpanded(int itemId);

		/** Records a click. */
		void setExpanded(int itemId, boolean expanded);
	}

	/**
	 * The calendar day ONE window line stamps (addendum U, line U3;
	 * {@code docs/bank-price-movement-addendum-U-2026-09-12.md}): the day this ROW actually compared against
	 * ({@link MovementRow#windowDay(MovementWindow)}) whenever it recorded one, and the status's own baseline day
	 * otherwise.
	 *
	 * <p>The two are the same day for every guide row, and they part company on a LIVE one. The live series counts
	 * back from the live snapshot's own UTC date (U1) while the guide baselines count back from Jagex's anchor day,
	 * and at any hour of the day where Jagex has not yet published the day's table those are different days - which
	 * is the bug addendum U was written for: a "1d" line stamped with the guide's day while the figure beside it
	 * compared against a bucket TWO days old. A row prints the day its own figure came from, so the day and the
	 * number on one line can never disagree.
	 *
	 * <p>{@code live} is the SWITCH, not the row: with live prices off this answers {@code thenDay} whatever the row
	 * carries, so a row list recorded while the switch was on cannot bleed a traded day into the guide-only block
	 * addenda K to S wrote (T8). {@code thenDay} is the fallback everywhere else too - a window with no traded
	 * bucket, a guide row while the switch is on, and a null window - so a row that recorded nothing stamps exactly
	 * what it stamped before addendum U.
	 *
	 * @param window  the window whose line is being written; null answers {@code thenDay}
	 * @param thenDay the status's baseline day for that window; null stamps {@link MovementMath#DASH}
	 * @param live    whether the {@code livePrices} switch is on
	 */
	@Nullable
	static LocalDate stampedDay(MovementRow row, @Nullable MovementWindow window, @Nullable LocalDate thenDay,
		boolean live) {
		if (!live) { return thenDay; }
		LocalDate day = row.windowDay(window);
		return day == null ? thenDay : day;
	}

	/**
	 * {@link #stampedDay} as the open block's "Was" line prints it (contract 1.1.2): the guide table's TIME
	 * ({@link MovementMath#formatTableTime}) when the line is the guide's and {@code thenSeconds} falls on
	 * {@code thenDay}, and the day alone otherwise - a live row's traded day, which is a whole UTC day, and every
	 * caller that has no time to give. The time is one unbreakable piece ({@code &nbsp;}), so where the line is too
	 * wide it moves to the next line whole rather than splitting "07 Sep" from "21:32 UTC" ({@link #cell}).
	 */
	private static String stampedText(MovementRow row, MovementWindow window, @Nullable LocalDate thenDay,
		long thenSeconds, boolean live) {
		LocalDate day = stampedDay(row, window, thenDay, live);
		boolean guideTable = day != null && day.equals(thenDay) && (!live || row.windowDay(window) == null);
		if (guideTable && thenSeconds > 0L && day.equals(RevisionRef.dayOf(thenSeconds))) {
			return MovementMath.formatTableTime(thenSeconds).replace(" ", "&nbsp;");
		}
		return MovementMath.formatDay(day);
	}

	/**
	 * The exact change with its sign - "+20,000", "-4,100", "0" - for the open block, where every figure is exact;
	 * the row itself shows the stack-style {@link MovementMath#formatDelta} ("+20k").
	 */
	private static String signedExact(@Nullable Long gp) {
		if (gp == null) { return MovementMath.DASH; }
		return (gp > 0L ? "+" : "") + MovementMath.formatExact(gp);
	}

	/** The price wiki's history page for an item: {@link #WIKI_ITEM_URL} + id. */
	public static String wikiUrl(int id) { return WIKI_ITEM_URL + id; }

	/** The Grand Exchange site's page for an item: {@link #GE_ITEM_URL} + id (K8). */
	public static String geUrl(int id) { return GE_ITEM_URL + id; }

	// ---------------------------------------------------------------- state

	public MovementRow row() { return row; }

	public boolean hovered() { return hovered; }

	/**
	 * The lighter ground under the pointer says "click to open", so only a CLOSED row wears it: an open row stays dark
	 * until it is collapsed again (the user, 2026-12-10).
	 */
	private void setHovered(boolean on) {
		hovered = on;
		setBackground(on && !expanded() ? ColorScheme.DARKER_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR);
	}

	/** What the second right-click entry does: the wiki's history page for this item, through the row's browser. */
	void openWiki() { browser.accept(wikiUrl(row.id())); }

	/** What the first right-click entry does: the item's Grand Exchange page, through the row's browser. */
	void openGrandExchange() { browser.accept(geUrl(row.id())); }

	@Nullable
	AsyncBufferedImage icon() { return icon; }

	/** {@link #DETAIL_BUILDS}: how many open blocks {@link #detail} has written in this JVM, for the tests. */
	static long detailBuilds() { return DETAIL_BUILDS.get(); }

	String nameText() { return nameLabel.getText(); }

	/** Line 2's opening figure as this row DREW it: the stack's value, fitted ({@link #stackText}). */
	String priceText() { return priceLabel.getText(); }

	/** The percentage, one dash, or the {@value #ALCH_TAG} tag on an untradeable row (Q5). */
	String changeText() { return changeLabel.getText(); }

	/**
	 * Line 2's gp figure as this row DREW it: what the whole STACK moved ({@link #stackGp}), compact in the
	 * thousands, or "" on a row with no movement - the dash beside it is already saying so. Line 3's figure is
	 * not reachable from here; nothing keeps it (see {@link #itemLine}).
	 */
	String gpText() { return gpLabel.getText(); }

	Color changeColor() { return changeLabel.getForeground(); }

	/** The colour of the 3 px left rail as this row was built; {@code DARKER_GRAY} means "no rail". */
	Color railColor() { return rail; }

	Component iconLabel() { return iconLabel; }
}
