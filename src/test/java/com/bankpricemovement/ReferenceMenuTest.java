package com.bankpricemovement;

import com.google.gson.Gson;
import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntConsumer;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import net.runelite.client.game.ItemManager;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 1.4.0 part 2: the right-click "Get reference price from" list, the picked row's words and its chart. */
public class ReferenceMenuTest
{
	private static final int SHARD = 23962;
	private static final int COMBAT = 23685;
	private static final String DOTS = "\u2022\u2022\u2022\u2022\u2022";

	private final ItemManager items = mock(ItemManager.class);
	private final IntConsumer pick = mock(IntConsumer.class);
	private PriceService.Status status;

	private static List<ReferencePrices.Option> options()
	{
		return ReferencePrices.shipped().options(SHARD);
	}

	@Before
	public void setUp()
	{
		status = status(true, 6_000);
	}

	/** A status holding one price per option: 100 x (index + 1), with the last two unpriced. */
	private static PriceService.Status status(boolean loggedIn, int alch)
	{
		final PriceService.Status s = mock(PriceService.Status.class);
		when(s.loggedIn()).thenReturn(loggedIn);
		final Long[] prices = new Long[options().size()];
		for (int i = 0; i < prices.length - 2; i++)
		{
			prices[i] = 100L * (i + 1);
		}
		prices[0] = 13_878L;
		when(s.references()).thenReturn(Collections.singletonMap(SHARD, prices));
		when(s.highAlch(SHARD)).thenReturn(alch);
		return s;
	}

	private static MovementRow alchRow(int id)
	{
		return new MovementRow(id, "Crystal shard", 10, true, 6_000L, null, null, null, 60_000L,
			MovementRow.PriceSource.ALCH);
	}

	private static MovementRow pickedRow()
	{
		return new MovementRow(SHARD, "Crystal shard", 10, true, 13_878L, 13_000L, 878L, 6.7, 138_780L,
			MovementRow.PriceSource.PARTS, options().get(0).parts, null, 10, 0, 0, 0, null);
	}

	private ReferenceMenu menu(MovementRow row, boolean hide)
	{
		return new ReferenceMenu(row, () -> status, hide, items, pick);
	}

	private static List<ReferenceMenu.Line> lines(ReferenceMenu menu)
	{
		menu.fill();
		final List<ReferenceMenu.Line> out = new ArrayList<>();
		for (Component c : menu.getMenuComponents())
		{
			if (c instanceof ReferenceMenu.Line)
			{
				out.add((ReferenceMenu.Line) c);
			}
		}
		return out;
	}

	/** The row's menu as it stands when it opens: the words of its entries. */
	private List<String> entries(MovementRow row)
	{
		final MovementRowPanel p = new MovementRowPanel(row, null, MovementWindow.D1, null);
		p.setReferences(menu(row, false));
		final JPopupMenu popup = p.getComponentPopupMenu();
		for (PopupMenuListener l : popup.getPopupMenuListeners())
		{
			l.popupMenuWillBecomeVisible(new PopupMenuEvent(popup));
		}
		final List<String> out = new ArrayList<>();
		for (Component c : popup.getComponents())
		{
			out.add(((JMenuItem) c).getText());
		}
		return out;
	}

	@Test
	public void theEntryIsOnlyOnAListedAlchOrPickedRowWhileLoggedIn() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			assertEquals(3, entries(alchRow(SHARD)).size());
			assertEquals("Get reference price from", entries(alchRow(SHARD)).get(2));
			assertEquals(3, entries(pickedRow()).size());
			assertEquals("not listed", 2, entries(alchRow(4151)).size());
			assertEquals("guide priced", 2, entries(new MovementRow(SHARD, "x", 1, false, 5L, 5L, 0L, 0.0, 5L,
				MovementRow.PriceSource.GUIDE)).size());
			assertEquals("parts of its own", 2, entries(new MovementRow(SHARD, "x", 1, false, 5L, 5L, 0L, 0.0, 5L,
				MovementRow.PriceSource.PARTS, Collections.singletonList(new BankItem.Part(4151, 1L, "Whip")), null, 1, 0, 0,
				0, null)).size());
			status = status(false, 6_000);
			assertEquals("logged out", 2, entries(alchRow(SHARD)).size());
			status = null;
			assertEquals(2, entries(alchRow(SHARD)).size());
		});
	}

	@Test
	public void highAlchFirstThenDearestAndTheUnpricedLastAndGreyed() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final List<ReferenceMenu.Line> lines = lines(menu(alchRow(SHARD), false));
			assertEquals(options().size() + 1, lines.size());
			assertEquals("High alch", lines.get(0).words);
			assertEquals("6,000", lines.get(0).gp);
			assertEquals(options().get(0).words, lines.get(1).words);
			assertEquals("13,878", lines.get(1).gp);
			assertEquals(options().get(0).level, lines.get(1).level);
			for (int i = 2; i < lines.size() - 2; i++)
			{
				assertTrue(lines.get(i).price <= lines.get(i - 1).price);
				assertTrue(lines.get(i).isEnabled());
			}
			for (int i = lines.size() - 2; i < lines.size(); i++)
			{
				assertEquals(MovementMath.DASH, lines.get(i).gp);
				assertFalse(lines.get(i).isEnabled());
			}
		});
	}

	@Test
	public void theTickIsOnTheOneInUseAndAClickSaves() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			List<ReferenceMenu.Line> lines = lines(menu(alchRow(SHARD), false));
			assertTrue(lines.get(0).ticked);
			assertEquals(1, lines.stream().filter(l -> l.ticked).count());
			lines = lines(menu(pickedRow(), false));
			assertFalse(lines.get(0).ticked);
			assertTrue(lines.get(1).ticked);
			assertEquals(1, lines.stream().filter(l -> l.ticked).count());
			click(lines.get(1));
			verify(pick).accept(COMBAT);
			click(lines.get(0));
			verify(pick).accept(0);
		});
	}

	private static void click(JMenuItem item)
	{
		for (java.awt.event.ActionListener l : item.getActionListeners())
		{
			l.actionPerformed(new ActionEvent(item, ActionEvent.ACTION_PERFORMED, ""));
		}
	}

	@Test
	public void hiddenAmountsAreMasked() throws Exception
	{
		MovementRowPanelTest.onEdt(() ->
		{
			final List<ReferenceMenu.Line> lines = lines(menu(alchRow(SHARD), true));
			assertEquals(DOTS, lines.get(0).gp);
			assertEquals(DOTS, lines.get(1).gp);
			assertEquals(MovementMath.DASH, lines.get(lines.size() - 1).gp);
		});
	}

	@Test
	public void thePickedRowSaysWhereItsPriceComesFrom()
	{
		assertEquals("Price from Divine super combat", MovementRowPanel.partsLine(pickedRow()));
		assertTrue(MovementRowPanel.detail(pickedRow(), MovementWindow.D1, null, 0L, ViewOptions.DEFAULT, false)
			.contains("Price from Divine super combat"));
	}

	private static String series(long... prices)
	{
		final StringBuilder sb = new StringBuilder("{\"data\":[");
		for (int i = 0; i < prices.length; i++)
		{
			sb.append(i == 0 ? "" : ",").append("{\"timestamp\":").append(1_700_000_000L + i * 3600L)
				.append(",\"avgHighPrice\":").append(prices[i]).append(",\"avgLowPrice\":").append(prices[i]).append('}');
		}
		return sb.append("]}").toString();
	}

	@Test
	public void aPickedRowsChartIsTheProductLessTheIngredientWithoutThePointsAtNothing() throws Exception
	{
		final FakeWiki wiki = new FakeWiki();
		// 5/2 of each, less 100: nothing, 150, less than nothing, 200, nothing.
		wiki.body = url -> url.endsWith("id=" + COMBAT) ? series(40, 100, 20, 120, 40) : series(40, 40, 40, 40, 40);
		final PriceHistoryClient client = new PriceHistoryClient(wiki.client(), new Gson(), new AtomicLong(1L)::get,
			Runnable::run);
		MovementRowPanelTest.onEdt(() ->
		{
			final MovementRowPanel p = new MovementRowPanel(pickedRow(), null, MovementWindow.D1, null);
			p.setHistory(client);
			p.toggleExpanded(p, null);
			// The first and the last point left are 150 and 200: the three at nothing or less are not drawn.
			assertEquals("+50  +33.3%", find(p).lineOne()[1]);
		});
	}

	private static RowChartBlock find(Container c)
	{
		for (Component child : c.getComponents())
		{
			if (child instanceof RowChartBlock)
			{
				return (RowChartBlock) child;
			}
			if (child instanceof Container && !(child instanceof JLabel) && find((Container) child) != null)
			{
				return find((Container) child);
			}
		}
		return null;
	}
}
