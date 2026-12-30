package com.bankpricemovement;

import java.awt.Component;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JSeparator;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import net.runelite.client.game.ItemManager;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

/** Release 1.4.0: the six pictures the sidebar button can wear, and the settings menu's list of them. */
public class SidebarIconTest
{
	/** The coin's own square: {@link CoinGlyph} draws nothing outside it. */
	private static final int COIN = 11;

	private static final class Memory extends PrefsDefaults
	{
		private SidebarIcon icon = SidebarIcon.STACKS;
		private final List<SidebarIcon> saved = new ArrayList<>();

		@Override
		public RowFilter load()
		{
			return null;
		}

		@Override
		public void save(RowFilter filter)
		{
		}

		@Override
		public SidebarIcon sidebarIcon()
		{
			return icon;
		}

		@Override
		public void saveSidebarIcon(SidebarIcon picked)
		{
			icon = picked;
			saved.add(picked);
		}
	}

	/** RuneLite stores the names: they are frozen from this release on. */
	@Test
	public void theStoredNamesAreFrozen()
	{
		final List<String> names = new ArrayList<>();
		for (SidebarIcon icon : SidebarIcon.values())
		{
			names.add(icon.name());
		}
		assertEquals(Arrays.asList("BARS_COIN", "BARS", "STACKS_COIN", "STACKS", "MONEYBAG_COIN", "MONEYBAG"), names);
		assertEquals("today's picture stays the default", SidebarIcon.BARS_COIN, new BankPriceMovementConfig() {}.sidebarIcon());
	}

	/** The bars and stacks without the coin are the same picture, nothing moved; the bag alone is drawn anew, bigger. */
	@Test
	public void withoutTheCoinOnlyTheCoinIsGone()
	{
		final SidebarIcon[] all = SidebarIcon.values();
		final List<Integer> seen = new ArrayList<>();
		for (int i = 0; i < all.length; i += 2)
		{
			assertTrue(all[i].coin);
			assertFalse(all[i + 1].coin);
			final BufferedImage with = NavIcon.create(all[i]);
			final BufferedImage without = NavIcon.create(all[i + 1]);
			assertEquals("the ground shows where the coin was", 0, without.getRGB(2, 2) >>> 24);
			assertEquals("the coin is whole", NavIcon.create(SidebarIcon.BARS_COIN).getRGB(4, 4), with.getRGB(4, 4));
			for (int y = 0; y < NavIcon.SIZE; y++)
			{
				for (int x = 0; x < NavIcon.SIZE; x++)
				{
					if ((x >= COIN || y >= COIN) && all[i] != SidebarIcon.MONEYBAG_COIN)
					{
						assertEquals(all[i] + " at " + x + ", " + y, without.getRGB(x, y), with.getRGB(x, y));
					}
				}
			}
			final int sum = Arrays.hashCode(without.getRGB(0, 0, NavIcon.SIZE, NavIcon.SIZE, null, 0, NavIcon.SIZE));
			assertFalse("three different pictures", seen.contains(sum));
			seen.add(sum);
		}
	}

	/** The bag without the coin is as big as the icon can hold and exactly centred: it reaches all four edges, evenly. */
	@Test
	public void theBagAloneFillsTheIconAndIsCentred()
	{
		final BufferedImage bag = NavIcon.create(SidebarIcon.MONEYBAG);
		final int last = NavIcon.SIZE - 1;
		boolean side = false;
		boolean top = false;
		boolean foot = false;
		for (int i = 0; i < NavIcon.SIZE; i++)
		{
			side |= bag.getRGB(0, i) >>> 24 != 0;
			top |= bag.getRGB(i, 0) >>> 24 != 0;
			foot |= bag.getRGB(i, last) >>> 24 != 0;
			for (int x = 0; x < NavIcon.SIZE; x++)
			{
				assertEquals("its outline is even at " + x + ", " + i, bag.getRGB(x, i) >>> 24, bag.getRGB(last - x, i) >>> 24);
			}
		}
		assertTrue("it reaches the sides, the top and the bottom", side && top && foot);
	}

	/** The settings menu's list stands last above the OK row, shows the stored choice, stores a pick, and Reset undoes it. */
	@Test
	public void theSettingsMenuPicksAndResetsThePicture() throws Exception
	{
		final Memory prefs = new Memory();
		SwingUtilities.invokeAndWait(() ->
		{
			final BankPriceMovementPanel panel = new BankPriceMovementPanel(mock(ItemManager.class), mock(PriceService.class),
				prefs);
			final JPopupMenu menu = panel.heroMenu();
			final int last = menu.getComponentCount() - 1;
			assertTrue(menu.getComponent(last - 2) instanceof JSeparator);
			final SidebarIconMenu<?> list = (SidebarIconMenu<?>) menu.getComponent(last - 1);
			for (PopupMenuListener l : menu.getPopupMenuListeners())
			{
				l.popupMenuWillBecomeVisible(new PopupMenuEvent(menu));
			}
			assertEquals("Sidebar icon: Stacks only", list.getText());
			final Component[] rows = list.getMenuComponents();
			assertEquals(SidebarIcon.values().length, rows.length);
			assertTrue(((JMenuItem) rows[3]).isSelected());

			((JMenuItem) rows[4]).doClick(0);
			assertEquals(Arrays.asList(SidebarIcon.MONEYBAG_COIN), prefs.saved);
			assertEquals("Sidebar icon: Bag with 2h coin", list.getText());

			panel.resetPresetsButton().doClick(0);
			assertEquals(SidebarIcon.BARS_COIN, prefs.icon);
			panel.stop();
		});
	}
}
