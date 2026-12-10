package com.bankpricemovement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.google.gson.Gson;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import javax.swing.JLabel;
import org.junit.Before;
import org.junit.Test;

/**
 * The open Items row's price chart (release 1.3.0, contract section 7): loading, chart and the text-block fallback, the range
 * buttons, the picked range, the amounts hidden, the single part's scaling - built for real on the EDT, with a
 * {@link FakeWiki} behind a real {@link PriceHistoryClient}.
 */
public class RowChartTest
{
	private static final long START = 1_700_000_000L;
	private FakeWiki wiki;
	private PriceHistoryClient client;

	@Before
	public void setUp()
	{
		wiki = new FakeWiki();
		client = new PriceHistoryClient(wiki.client(), new Gson(), new AtomicLong(1L)::get, Runnable::run);
	}

	private static MovementRow bow(int quantity)
	{
		return new MovementRow(20997, "Twisted bow", quantity, false, 1_000L, 900L, 100L, 100d * 100 / 900, 1_000L * quantity,
			MovementRow.PriceSource.GUIDE);
	}

	private static MovementRow parts(int count, long per)
	{
		final BankItem.Part part = new BankItem.Part(23956, count, "Crystal armour seed");
		part.per = per;
		return new MovementRow(23975, "Crystal body", 1, false, 1_000L, 900L, 100L, 11.1, 1_000L, MovementRow.PriceSource.PARTS,
			Collections.singletonList(part), null, 0, 0, 0, 0, null);
	}

	private MovementRowPanel row(MovementRow row, MovementWindow window, boolean hide, MovementRowPanel.Expansion seam)
	{
		final MovementRowPanel p = new MovementRowPanel(row, null, window, null, 0L, ViewOptions.DEFAULT, url ->
		{
		}, seam, hide, null);
		// A row's chart opens on 30d whatever the window (the user's 1b); these tests name the range they want as the
		// player's pick on that item would, and leave an earlier pick alone.
		client.picked.putIfAbsent(row.id(), PriceHistoryRange.values()[window.ordinal()]);
		p.setHistory(client);
		return p;
	}

	private MovementRowPanel row(MovementRow row)
	{
		return row(row, MovementWindow.D1, false, null);
	}

	private static void click(Component target, int id, int x, int y)
	{
		final MouseEvent e = new MouseEvent(target, id, 0L, InputEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1);
		for (MouseListener l : target.getMouseListeners())
		{
			if (id == MouseEvent.MOUSE_CLICKED)
			{
				l.mouseClicked(e);
			}
			else if (id == MouseEvent.MOUSE_PRESSED)
			{
				l.mousePressed(e);
			}
		}
	}

	private static void moveOver(Component target, int x, int y)
	{
		final MouseEvent e = new MouseEvent(target, MouseEvent.MOUSE_MOVED, 0L, 0, x, y, 0, false);
		for (MouseMotionListener l : target.getMouseMotionListeners())
		{
			l.mouseMoved(e);
		}
	}

	private static void open(MovementRowPanel p)
	{
		p.toggleExpanded(p, null);
	}

	@SuppressWarnings("unchecked")
	private static <T extends Component> T find(Container c, Class<T> type)
	{
		for (Component child : c.getComponents())
		{
			if (type.isInstance(child))
			{
				return (T) child;
			}
			if (child instanceof Container)
			{
				final T found = find((Container) child, type);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}

	private static RowChartBlock block(MovementRowPanel p)
	{
		return find(p, RowChartBlock.class);
	}

	/** The text of the open block the row shows when it has no chart: the label whose text is HTML. */
	private static String text(MovementRowPanel p)
	{
		for (Component c : p.getComponents())
		{
			if (c instanceof JLabel && ((JLabel) c).getText().startsWith("<html>") && c.isVisible())
			{
				return ((JLabel) c).getText();
			}
		}
		return null;
	}

	private static JLabel button(MovementRowPanel p, String label)
	{
		for (Component c : find(block(p), BankHistoryView.RangeBar.class).getComponents())
		{
			if (((JLabel) c).getText().equals(label))
			{
				return (JLabel) c;
			}
		}
		throw new AssertionError("no button " + label);
	}

	@Test
	public void aRowThatIsOpenAsksOnceAndAClosedRowAsksNothing() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			assertEquals("closed: nothing is asked", 0, wiki.urls.size());
			open(p);
			assertEquals(1, wiki.urls.size());
			assertTrue(wiki.urls.get(0).endsWith("timestep=1h&id=20997"));
			assertNotNull(block(p));
		});
	}

	@Test
	public void theBlockIsAsTallLoadingAsLoadedAndTheRowDoesNotJump() throws Exception
	{
		wiki.deferred = true;
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(7));
			open(p);
			final Dimension loading = p.getPreferredSize();
			assertEquals("the prices are on their way", "", block(p).lineOne()[1]);
			assertEquals("the exact price is already there", "1,000 gp each", block(p).lineOne()[0]);
			wiki.flush();
			assertFalse("a chart now", block(p).lineOne()[1].isEmpty());
			assertEquals(loading, p.getPreferredSize());
		});
	}

	@Test
	public void theChartsChangeIsTheLastPointAgainstTheFirstOfTheRange() throws Exception
	{
		wiki.body = url -> FakeWiki.series(START, 30, 1_000L);
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			open(p);
			// 1d keeps the last 24 hours: 25 points of 10 gp steps, 240 gp up from 1,050 to 1,290.
			final String right = block(p).lineOne()[1];
			assertEquals("+240  +22.8%", right);
		});
	}

	@Test
	public void aRowWithNothingToChartKeepsTodaysTextBlock() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRow alch = new MovementRow(1, "Rune thing", 3, false, 500L, null, null, null, 1_500L,
				MovementRow.PriceSource.ALCH);
			final MovementRowPanel p = row(alch);
			final MovementRowPanel plain = new MovementRowPanel(alch, null, MovementWindow.D1, null);
			open(p);
			open(plain);
			assertEquals(0, wiki.urls.size());
			assertNull(block(p));
			assertEquals(plain.getPreferredSize(), p.getPreferredSize());
			assertEquals(text(plain), text(p));
		});
	}

	@Test
	public void aFailedRequestOrTooFewPointsFallBackToTodaysText() throws Exception
	{
		for (int k = 0; k < 2; k++)
		{
			wiki.urls.clear();
			wiki.body = k == 0 ? url -> null : url -> FakeWiki.series(START, 1, 100L);
			client.stop();
			client = new PriceHistoryClient(wiki.client(), new Gson(), new AtomicLong(1L)::get, Runnable::run);
			MovementRowPanelTest.onEdt(() ->
			{
				final MovementRow row = bow(4);
				final MovementRowPanel p = row(row);
				final MovementRowPanel plain = new MovementRowPanel(row, null, MovementWindow.D1, null);
				open(p);
				open(plain);
				assertNotNull(text(p));
				assertEquals(text(plain), text(p));
				assertEquals(plain.getPreferredSize(), p.getPreferredSize());
				assertTrue(p.expanded());
			});
		}
	}

	@Test
	public void aRangeClickAsksOnceAndKeepsTheRowOpen() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			open(p);
			click(button(p, "30d"), MouseEvent.MOUSE_PRESSED, 3, 3);
			assertEquals(2, wiki.urls.size());
			assertTrue(wiki.urls.get(1).endsWith("timestep=6h&id=20997"));
			click(button(p, "30d"), MouseEvent.MOUSE_CLICKED, 3, 3);
			click(block(p), MouseEvent.MOUSE_CLICKED, 3, 3);
			assertTrue("a click in the chart block never closes the row", p.expanded());
			assertEquals(2, wiki.urls.size());
		});
	}

	/**
	 * The user's live look, 2026-12-10: with the window on 1d and the row's chart switched to 30d or 90d the dot stayed in
	 * the chart's first stretch. The pointer was read against the range the block was BUILT with, not the one picked.
	 */
	@Test
	public void thePointerFollowsTheRangePickedOnTheRowNotTheOneItOpenedWith() throws Exception
	{
		wiki.body = url -> FakeWiki.series(START, 200, 1_000L);
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1), MovementWindow.D1, false, null);
			open(p);
			click(button(p, "7d"), MouseEvent.MOUSE_PRESSED, 3, 3);
			final RowChartBlock b = block(p);
			b.setSize(RowChartBlock.W, b.getPreferredSize().height);
			moveOver(b, RowChartBlock.W - 2, 30);
			assertEquals("the right edge is the range's last point", "2,990 gp", b.readout(0)[1]);
			moveOver(b, 2, 30);
			assertEquals("the left edge is its first, seven days before", "1,310 gp", b.readout(0)[1]);
			moveOver(b, RowChartBlock.W / 2, 30);
			assertEquals("and the middle is the middle", "2,150 gp", b.readout(0)[1]);
		});
	}

	private static void rightClick(Component target, int x, int y)
	{
		final MouseEvent e = new MouseEvent(target, MouseEvent.MOUSE_RELEASED, 0L, 0, x, y, 1, true, MouseEvent.BUTTON3);
		for (MouseListener l : target.getMouseListeners())
		{
			l.mouseReleased(e);
		}
	}

	/**
	 * The user's ask, 2026-12-10: click two points and read the price difference, the percent and how far apart; a third
	 * click or a right click - with one dot or two - clears and gives the live dot back.
	 */
	@Test
	public void twoClicksMeasureBetweenTwoPointsAndAThirdOrARightClickClears() throws Exception
	{
		wiki.body = url -> FakeWiki.series(START, 30, 100L);
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			open(p);
			final RowChartBlock b = block(p);
			b.setSize(RowChartBlock.W, b.getPreferredSize().height);
			assertNull("nothing pinned, nothing measured", b.measure(false));

			click(b, MouseEvent.MOUSE_PRESSED, 2, 30);
			assertNull("one point is no measure yet", b.measure(false));
			assertEquals("the row names the pinned point", "150 gp", b.readout(0)[1]);
			assertEquals("and asks for the second", "click a 2nd", b.readout(0)[2]);
			assertFalse("the row's right-click menu stays shut over the block while a point is pinned", b.getInheritsPopupMenu());

			moveOver(b, RowChartBlock.W - 2, 30);
			assertEquals("the measure follows the pointer", "24 hours", b.measure(false)[0]);
			assertEquals("+240 gp", b.measure(false)[1]);
			assertEquals("+160.0%", b.measure(false)[2]);
			assertEquals("the short form for a row too wide", "+240", b.measure(true)[1]);

			click(b, MouseEvent.MOUSE_PRESSED, RowChartBlock.W - 2, 30);
			moveOver(b, 100, 30);
			assertEquals("pinned at both ends it no longer follows the pointer", "+240 gp", b.measure(false)[1]);
			moveOver(b, 50, 150);
			assertEquals("and it stays when the pointer leaves the plot", "24 hours", b.measure(false)[0]);

			click(b, MouseEvent.MOUSE_PRESSED, 100, 30);
			assertNull("a third click clears", b.measure(false));
			assertTrue(b.getInheritsPopupMenu());
			moveOver(b, RowChartBlock.W - 2, 30);
			assertEquals("and the live dot's row is back", "0 traded", b.readout(0)[2]);

			// Measured from the earlier point to the later, whichever was clicked first.
			click(b, MouseEvent.MOUSE_PRESSED, RowChartBlock.W - 2, 30);
			click(b, MouseEvent.MOUSE_PRESSED, 2, 30);
			assertEquals("+240 gp", b.measure(false)[1]);
			rightClick(b, 100, 30);
			assertNull("a right click clears two dots", b.measure(false));

			click(b, MouseEvent.MOUSE_PRESSED, 2, 30);
			rightClick(b, 100, 100);
			moveOver(b, 50, 150);
			assertNull("and one dot, anywhere on the block", b.readout(0));
			rightClick(b, 100, 30);
			assertTrue("with nothing pinned a right click is the row's menu again", b.getInheritsPopupMenu());

			click(b, MouseEvent.MOUSE_PRESSED, 2, 30);
			click(b, MouseEvent.MOUSE_PRESSED, RowChartBlock.W - 2, 30);
			click(b, MouseEvent.MOUSE_PRESSED, RowChartBlock.W - 5, 62);
			assertNull("the x at the row's end clears too", b.measure(false));

			click(b, MouseEvent.MOUSE_PRESSED, 2, 30);
			click(b, MouseEvent.MOUSE_PRESSED, RowChartBlock.W - 2, 30);
			click(button(p, "7d"), MouseEvent.MOUSE_PRESSED, 3, 3);
			assertNull("picking another range clears", block(p).measure(false));
			assertTrue("the row stayed open through all of it", p.expanded());
		});
	}

	@Test
	public void aMeasuresGpIsMaskedWhileTheAmountsAreHidden() throws Exception
	{
		wiki.body = url -> FakeWiki.series(START, 30, 100L);
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1), MovementWindow.D1, true, null);
			open(p);
			final RowChartBlock b = block(p);
			b.setSize(RowChartBlock.W, b.getPreferredSize().height);
			click(b, MouseEvent.MOUSE_PRESSED, 2, 30);
			click(b, MouseEvent.MOUSE_PRESSED, RowChartBlock.W - 2, 30);
			assertEquals(AmountMask.SHORT, b.measure(false)[1]);
			assertEquals("the percent and the gap stay", "+160.0%", b.measure(false)[2]);
			assertEquals("24 hours", b.measure(false)[0]);
		});
	}

	@Test
	public void aClickOnTheFaceClosesTheRow() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			open(p);
			click(p, MouseEvent.MOUSE_CLICKED, 3, 3);
			assertFalse(p.expanded());
		});
	}

	@Test
	public void thePickedRangeSurvivesARebuiltRowAndAFreshRowOpensOnThirtyDays() throws Exception
	{
		final boolean[] open = {false};
		final MovementRowPanel.Expansion seam = new MovementRowPanel.Expansion()
		{
			@Override
			public boolean isExpanded(int itemId)
			{
				return open[0];
			}

			@Override
			public void setExpanded(int itemId, boolean expanded)
			{
				open[0] = expanded;
			}
		};
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1), MovementWindow.D1, false, seam);
			open(p);
			click(button(p, "90d"), MouseEvent.MOUSE_PRESSED, 3, 3);
			wiki.urls.clear();
			final MovementRowPanel rebuilt = row(bow(1), MovementWindow.D1, false, seam);
			assertTrue("rebuilt open", rebuilt.expanded());
			assertNotNull(block(rebuilt));
			assertEquals(PriceHistoryRange.D90, client.picked.get(20997));
			assertTrue("the 90d the player picked (6h, already kept), not the 1d window", wiki.urls.isEmpty());
		});
		client = new PriceHistoryClient(wiki.client(), new Gson(), new AtomicLong(1L)::get, Runnable::run);
		wiki.urls.clear();
		for (MovementWindow window : new MovementWindow[]{MovementWindow.D1, MovementWindow.D180})
		{
			MovementRowPanelTest.onEdt(() ->
			{
				final MovementRowPanel fresh = new MovementRowPanel(bow(1), null, window, null, 0L, ViewOptions.DEFAULT, url ->
				{
				}, null, false, null);
				fresh.setHistory(client);
				open(fresh);
			});
			assertTrue("a row nobody picked a range on opens on 30d whatever the window is: " + wiki.urls,
				wiki.urls.get(0).contains("timestep=6h"));
			assertNull("and opening it picks nothing", client.picked.get(20997));
			client = new PriceHistoryClient(wiki.client(), new Gson(), new AtomicLong(1L)::get, Runnable::run);
			wiki.urls.clear();
		}
	}

	@Test
	public void whileTheAmountsAreHiddenEveryFigureIsMaskedAndThePercentStays() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(5), MovementWindow.D1, true, null);
			open(p);
			final RowChartBlock b = block(p);
			assertEquals(AmountMask.AMOUNT + " gp each", b.lineOne()[0]);
			assertEquals(AmountMask.SHORT + "  +160.0%", b.lineOne()[1]);
			b.setSize(RowChartBlock.W, b.getPreferredSize().height);
			moveOver(b, 100, 30);
			assertTrue("the hover price is masked", b.readout(0)[1].startsWith(AmountMask.AMOUNT));
			assertEquals("line 1 keeps the masked price while the pointer is on the plot", AmountMask.AMOUNT + " gp each", b.lineOne()[0]);
		});
	}

	@Test
	public void thePointerOnThePlotNamesTheNearestPointsDateAndExactPrice() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			open(p);
			final RowChartBlock b = block(p);
			b.setSize(RowChartBlock.W, b.getPreferredSize().height);
			moveOver(b, RowChartBlock.W - 2, 30);
			final String date = Instant.ofEpochSecond(START + 29 * 3600L).atZone(ZoneId.systemDefault())
				.format(DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.ENGLISH));
			assertEquals(date, b.readout(0)[0]);
			assertEquals("390 gp", b.readout(0)[1]);
			assertEquals("how many traded in that step", "0 traded", b.readout(0)[2]);
			assertEquals("the short form drops the weekday", date.substring(4), b.readout(1)[0]);
			assertEquals("line 1 never changes under the pointer", "1,000 gp each", b.lineOne()[0]);
			moveOver(b, 50, 80);
			assertNull("off the plot the row under it is the low-to-high bar again", b.readout(0));
		});
	}

	@Test
	public void aRowValuedAsOneKindOfPartChartsThatPartScaledByItsCount() throws Exception
	{
		wiki.body = url -> FakeWiki.series(START, 30, 100L);
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(parts(3, 0L));
			open(p);
			assertTrue(wiki.urls.get(0).endsWith("id=23956"));
			// 1d: 25 points, 100 + 50 .. 100 + 290: 240 up, times three is 720 up from 450.
			assertEquals("+720  +160%", block(p).lineOne()[1].replace("+160.0", "+160"));
		});
		wiki.urls.clear();
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel bond = row(parts(9, 10L));
			open(bond);
			assertEquals("the bond's nine tenths", "+216  +160%", block(bond).lineOne()[1].replace("+160.0", "+160"));
		});
	}

	@Test
	public void severalKindsOfPartAndCoinsHaveNoChart() throws Exception
	{
		final BankItem.Part a = new BankItem.Part(1, 1L, "A");
		final BankItem.Part b = new BankItem.Part(2, 1L, "B");
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRow two = new MovementRow(5, "Two", 1, false, 1_000L, 900L, 100L, 11.1, 1_000L,
				MovementRow.PriceSource.PARTS, java.util.Arrays.asList(a, b), null, 0, 0, 0, 0, null);
			final MovementRowPanel p = row(two);
			open(p);
			assertNull(block(p));
			assertEquals(0, wiki.urls.size());
		});
	}

	@Test
	public void aRangeWithTooFewTradesKeepsTheChartAndALongerRangeDrawsIt() throws Exception
	{
		wiki.body = url -> "{\"data\":[{\"timestamp\":" + START + ",\"avgHighPrice\":100,\"avgLowPrice\":100},"
			+ "{\"timestamp\":" + (START + 864_000L) + ",\"avgHighPrice\":150,\"avgLowPrice\":150}]}";
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			open(p);
			assertNotNull("still the chart, not the text", block(p));
			assertTrue(block(p).isVisible());
			assertEquals("no range change", "", block(p).lineOne()[1]);
			assertEquals("the price stays", "1,000 gp each", block(p).lineOne()[0]);
			click(button(p, "30d"), MouseEvent.MOUSE_PRESSED, 3, 3);
			assertEquals("+50  +50.0%", block(p).lineOne()[1]);
			assertTrue(p.expanded());
		});
	}

	@Test
	public void theWindowEndsAtNowForAStaleItemAndAtTheLastPointForAnActiveOne() throws Exception
	{
		final AtomicLong clock = new AtomicLong((START + 29 * 3600L + 2 * 86_400L) * 1000L);
		client = new PriceHistoryClient(wiki.client(), new Gson(), clock::get, Runnable::run);
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			open(p);
			assertEquals("the last trade is two days back: nothing in the last day", "", block(p).lineOne()[1]);
			click(button(p, "180d"), MouseEvent.MOUSE_PRESSED, 3, 3);
			assertFalse("a long range ends at the last point and draws", block(p).lineOne()[1].isEmpty());
		});
	}

	private static MovementRow namedPart(String name)
	{
		return new MovementRow(23975, "Crystal body", 1, false, 1_000L, 900L, 100L, 11.1, 1_000L, MovementRow.PriceSource.PARTS,
			Collections.singletonList(new BankItem.Part(23956, 3L, name)), null, 0, 0, 0, 0, null);
	}

	@Test
	public void longNotesAreWrappedAndCountedInTheBlocksHeight() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel a = row(namedPart("Seed"));
			final MovementRowPanel b = row(namedPart("Crystal armour seed of the long and winding road to a very remote place"));
			open(a);
			open(b);
			assertTrue("the long note takes more lines",
				b.getPreferredSize().height >= a.getPreferredSize().height + 15);
		});
	}

	@Test
	public void thePickedRangeIsPerRowItemNotPerChartedId() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel body = row(parts(3, 0L));
			open(body);
			click(button(body, "90d"), MouseEvent.MOUSE_PRESSED, 3, 3);
			assertEquals(PriceHistoryRange.D90, client.picked.get(23975));
			assertNull(client.picked.get(23956));
			wiki.urls.clear();
			final MovementRow seed = new MovementRow(23956, "Crystal armour seed", 1, false, 1_000L, 900L, 100L, 11.1,
				1_000L, MovementRow.PriceSource.GUIDE);
			open(row(seed, MovementWindow.D180, false, null));
			assertEquals(1, wiki.urls.size());
			assertTrue(wiki.urls.get(0).endsWith("timestep=24h&id=23956"));
		});
	}

	@Test
	public void aFlatSeriesDrawsItsFigureOnce() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = row(bow(1));
			open(p);
			final RowChartBlock b = block(p);
			final long[] t = new long[10];
			final long[] v = new long[10];
			for (int i = 0; i < 10; i++)
			{
				t[i] = START + i * 3600L;
				v[i] = 100L;
			}
			b.show(PriceHistoryRange.D1, new PriceSeries(t, v), t[9]);
			b.setSize(RowChartBlock.W, b.getPreferredSize().height);
			final java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(RowChartBlock.W, b.getHeight(),
				java.awt.image.BufferedImage.TYPE_INT_RGB);
			final java.awt.Graphics2D g = image.createGraphics();
			b.paint(g);
			g.dispose();
			assertTrue("a figure above the point", ink(image, 22, 33));
			assertFalse("none below it", ink(image, 40, 50));
		});
	}

	/** Whether any pixel of the rows {@code from} to {@code to} (all columns) is not the background. */
	private static boolean ink(java.awt.image.BufferedImage image, int from, int to)
	{
		for (int y = from; y <= to; y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				if ((image.getRGB(x, y) & 0xFFFFFF) != 0)
				{
					return true;
				}
			}
		}
		return false;
	}
}
