package com.bankpricemovement;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.swing.ButtonGroup;
import javax.swing.JMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.FontManager;

/**
 * The "Sidebar icon" submenu of a plugin's settings menu (STANDARD.md A5, the sidebar icon choice): one radio row a
 * choice, in the array's order, white 12 px plain, each row with its real 16 px icon painted at its right end. The
 * menu's own text is "Sidebar icon: " and the current choice's words ({@code toString}) once {@link #select} has been
 * called. A row takes the left mouse release over itself ({@code doClick}), so Swing does not close the menu; a pick
 * runs {@code onPick}, which writes the setting. The choice type is generic so the menu is tested without a plugin.
 *
 * <p>Kit copy since 2026-12-08, from 2h Sailing Shipwright's {@code iconMenu} and {@code IconChoice}. Optional: a
 * plugin lists its target under "uses" (every plugin with a sidebar does).
 *
 * <p>Choice: a {@link #select} of a value no row holds leaves the selection alone and the title still follows.
 *
 * @param <E> the type of a choice, usually the setting's enum
 */
final class SidebarIconMenu<E> extends JMenu
{
	/** The menu's title, before a choice is shown. */
	static final String TITLE = "Sidebar icon";

	/** The picture's size at a row's right end, and the gap Swing's own width leaves before it, in px. */
	private static final int PICTURE_SIZE = 16;
	private static final int PICTURE_GAP = 8;
	private static final float FONT_SIZE = 12f;

	private final List<E> choices;
	private final List<Row> rows = new ArrayList<>();

	/**
	 * @param choices the choices, in the order the rows take
	 * @param picture the 16 px icon of a choice
	 * @param onPick what a pick does: writes the setting
	 */
	SidebarIconMenu(E[] choices, Function<E, BufferedImage> picture, Consumer<E> onPick)
	{
		super(TITLE);
		this.choices = new ArrayList<>(Arrays.asList(choices));
		setFont(font());
		final ButtonGroup group = new ButtonGroup();
		for (E choice : choices)
		{
			final Row row = new Row(choice.toString(), picture.apply(choice));
			row.addActionListener(e ->
			{
				select(choice);
				onPick.accept(choice);
			});
			group.add(row);
			rows.add(row);
			add(row);
		}
	}

	/** Titles the menu with {@code current} and selects its row (a value no row holds leaves the selection alone). */
	void select(E current)
	{
		setText(TITLE + ": " + current);
		for (int i = 0; i < choices.size(); i++)
		{
			if (choices.get(i).equals(current))
			{
				rows.get(i).setSelected(true);
			}
		}
	}

	private static Font font()
	{
		return FontManager.getDefaultFont().deriveFont(FONT_SIZE);
	}

	/** A radio row with its picture at the right end; it takes the left release itself so the menu stays open. */
	private static final class Row extends JRadioButtonMenuItem
	{
		private final BufferedImage picture;

		Row(String text, BufferedImage picture)
		{
			super(text);
			this.picture = picture;
			setFont(font());
			setForeground(Color.WHITE);
		}

		@Override
		public Dimension getPreferredSize()
		{
			final Dimension size = super.getPreferredSize();
			return new Dimension(size.width + PICTURE_GAP + PICTURE_SIZE, size.height);
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			super.paintComponent(g);
			g.drawImage(picture, getWidth() - getInsets().right - PICTURE_SIZE, (getHeight() - PICTURE_SIZE) / 2, null);
		}

		@Override
		protected void processMouseEvent(MouseEvent e)
		{
			if (e.getID() == MouseEvent.MOUSE_RELEASED && contains(e.getPoint()))
			{
				// Choice: Swing's own handler clicks a row on ANY button's release, so another button's release over
				// the row is swallowed here too: it picks nothing and closes nothing.
				if (SwingUtilities.isLeftMouseButton(e))
				{
					doClick(0);
					// The click leaves the row un-armed; arming it again keeps its hover highlight under the mouse.
					getModel().setArmed(true);
				}
				e.consume();
				return;
			}
			super.processMouseEvent(e);
		}
	}
}
