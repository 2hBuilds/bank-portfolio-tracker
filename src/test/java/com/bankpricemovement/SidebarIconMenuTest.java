package com.bankpricemovement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JMenuItem;
import javax.swing.JRadioButtonMenuItem;
import org.junit.Test;

/**
 * The sidebar icon submenu: one radio row a choice with its words, the title that follows the pick, the picture at
 * the row's right end, and the left release that picks without closing the menu. Kit copy since 2026-12-08, from 2h
 * Sailing Shipwright.
 */
public class SidebarIconMenuTest
{
	/** Three stand-in choices with words that differ from their names. */
	private enum Pick
	{
		A("First words"),
		B("Second words"),
		C("Third words");

		private final String words;

		Pick(String words)
		{
			this.words = words;
		}

		@Override
		public String toString()
		{
			return words;
		}
	}

	private static final Color MARKER = new Color(255, 0, 255);

	/** A solid 16 x 16 picture in the marker colour. */
	private static BufferedImage picture(Pick pick)
	{
		final BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		final Graphics2D g = img.createGraphics();
		try
		{
			g.setColor(MARKER);
			g.fillRect(0, 0, 16, 16);
		}
		finally
		{
			g.dispose();
		}
		return img;
	}

	private static SidebarIconMenu<Pick> menu(List<Pick> picked)
	{
		return new SidebarIconMenu<>(Pick.values(), SidebarIconMenuTest::picture, picked::add);
	}

	private static JRadioButtonMenuItem row(SidebarIconMenu<Pick> menu, int index)
	{
		return (JRadioButtonMenuItem) menu.getMenuComponent(index);
	}

	private static MouseEvent release(JMenuItem row, int button, int x, int y)
	{
		return new MouseEvent(row, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0, x, y, 1, false, button);
	}

	@Test
	public void oneRowAChoiceInOrderWithItsWords()
	{
		final SidebarIconMenu<Pick> menu = menu(new ArrayList<>());
		assertEquals(3, menu.getMenuComponentCount());
		for (int i = 0; i < 3; i++)
		{
			final JRadioButtonMenuItem row = row(menu, i);
			assertEquals(Pick.values()[i].toString(), row.getText());
			assertEquals(Color.WHITE, row.getForeground());
			assertEquals(12f, row.getFont().getSize2D(), 0.001f);
			assertFalse(row.getFont().isBold());
		}
	}

	@Test
	public void selectTitlesTheMenuAndPicksTheRow()
	{
		final SidebarIconMenu<Pick> menu = menu(new ArrayList<>());
		assertEquals("Sidebar icon", menu.getText());
		menu.select(Pick.B);
		assertEquals("Sidebar icon: Second words", menu.getText());
		assertFalse(row(menu, 0).isSelected());
		assertTrue(row(menu, 1).isSelected());
		assertFalse(row(menu, 2).isSelected());
	}

	@Test
	public void aPickWritesTheChoiceAndTheTitleFollows()
	{
		final List<Pick> picked = new ArrayList<>();
		final SidebarIconMenu<Pick> menu = menu(picked);
		menu.select(Pick.A);
		row(menu, 2).doClick();
		assertEquals(1, picked.size());
		assertEquals(Pick.C, picked.get(0));
		assertEquals("Sidebar icon: Third words", menu.getText());
		assertTrue(row(menu, 2).isSelected());
	}

	@Test
	public void aRowPaintsItsPictureAtItsRightEnd()
	{
		final SidebarIconMenu<Pick> menu = menu(new ArrayList<>());
		final JRadioButtonMenuItem row = row(menu, 0);
		final Dimension size = row.getPreferredSize();
		final JRadioButtonMenuItem plain = new JRadioButtonMenuItem(row.getText());
		plain.setFont(row.getFont());
		assertEquals(plain.getPreferredSize().width + 24, size.width);

		row.setSize(size);
		final BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_ARGB);
		final Graphics2D g = image.createGraphics();
		try
		{
			row.paint(g);
		}
		finally
		{
			g.dispose();
		}
		final int left = size.width - row.getInsets().right - 16;
		final int middle = size.height / 2;
		for (int x = 0; x < size.width; x++)
		{
			final boolean marker = image.getRGB(x, middle) == MARKER.getRGB();
			if (x >= left && x < left + 16)
			{
				assertTrue("the picture's pixel at " + x, marker);
			}
			else
			{
				assertFalse("no marker outside the picture at " + x, marker);
			}
		}
	}

	@Test
	public void aLeftReleaseOverARowPicksItAndIsConsumed()
	{
		final List<Pick> picked = new ArrayList<>();
		final SidebarIconMenu<Pick> menu = menu(picked);
		final JRadioButtonMenuItem row = row(menu, 1);
		row.setSize(row.getPreferredSize());

		final MouseEvent right = release(row, MouseEvent.BUTTON3, 3, 3);
		row.dispatchEvent(right);
		assertTrue("a right release picks nothing", picked.isEmpty());

		final MouseEvent outside = release(row, MouseEvent.BUTTON1, -5, 3);
		row.dispatchEvent(outside);
		assertTrue("a release outside the row picks nothing", picked.isEmpty());

		final MouseEvent left = release(row, MouseEvent.BUTTON1, 3, 3);
		row.dispatchEvent(left);
		assertEquals(1, picked.size());
		assertEquals(Pick.B, picked.get(0));
		assertTrue(left.isConsumed());
	}
}
