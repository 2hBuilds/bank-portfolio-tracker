package com.bankpricemovement;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Guards the flat shape of {@link BankPriceMovementConfig} (contract C39). RuneLite's
 * {@code ConfigManager.setDefaultConfiguration} only walks {@code getDeclaredMethods()} of the config
 * interface, while {@code ConfigManager.getConfigDescriptor} builds the panel from {@code getMethods()}.
 * An item inherited from a super-interface is therefore rendered but never gets a stored default, and
 * {@code ConfigPanel.createComboBox} then throws an uncaught NPE out of {@code Enum.valueOf(type, null)},
 * so the config panel cannot open at all. Cloned from {@code LootAndBeamConfigTest}, which guards the same
 * thing for the other plugin.
 */
public class BankPriceMovementConfigTest
{
	/** Addendum N's look switch, deleted by addendum O before the first build the Hub served. */
	private static final String LEGACY_LOOK_KEY = "look";
	/** Addendum Q's stack-value switch, deleted by addendum AO before the first build the Hub served. */
	private static final String LEGACY_HOLDING_KEY = "holdingOnRows";

	private static final List<String> EXPECTED_KEYS = Arrays.asList(
		"gpMin",
		"gpMax",
		// Addendum Z line Z1: it landed as the fourteenth key and is the thirteenth since addendum AO, and it is
		// the only free-text one - the three quick bands the fold's chips offer, as one line of gp shorthand. It
		// sits beside the two bounds because it is about the same thing they are.
		"bandPresets",
		// Addendum AA line AA1: it landed as the fifteenth key and is the fourteenth since addendum AO - whether
		// the fold those chips live in is open. Directly after the presets, because it decides whether they are
		// on screen at all.
		"foldOpen",
		"sortMode",
		"sortDescending",
		"window",
		// Addendum O line O2: the bank value card's three show/hide switches. Addendum N's "look" was deleted
		// with the One Bar design (O1); no build the Hub served ever stored it, so nothing sweeps it off profiles.
		"showBankValue",
		"showBankMoveGp",
		"showBankMovePct",
		// Addendum Q line Q3: the gear menu's view switches, carried as one ViewOptions. It brought THREE and has
		// two - addendum AO line AO1 deleted "holdingOnRows", the second key to go for good after addendum N's
		// "look", and theHoldingSwitchIsGone below is the guard that keeps it gone.
		"countCash",
		"countUntradeables",
		// Addendum T line T1: the live-traded-price switch, the third field of the same ViewOptions since AO
		// (it landed as the fourth).
		"livePrices",
		// Addendum Y line Y1: the carried switch, the fourth field of the same ViewOptions since AO (it landed as
		// the fifth) and the thirteenth key added to the group. On by default, unlike the two switches beside it.
		"countInventory",
		// 1.0.9 part 3: the Grand Exchange switch, the sixth field of the same ViewOptions and the seventeenth key
		// - the player's offers counted and listed beside the bank's stacks. On by default, like the carried one.
		"countGrandExchange",
		// Addendum AU: the sixteenth key and the last on the page - the tab the sidebar opens on (Items unless the
		// player chose Net Worth History). The player's choice, never the last tab used.
		"startTab",
		// 1.0.9 part 5: the eighteenth key and the only HIDDEN one - whether the Net Worth History tab shows the days
		// recorded before 1.0.9. The check box on the tab is its control; the settings page does not list it.
		"includeLegacyHistory",
		// 1.1.0 part B: the nineteenth and twentieth keys - the colour a rise and a fall are drawn in, on both tabs.
		// VISIBLE on the page (a colour needs no question asked first), and rows of the sidebar's settings menu.
		"upColour",
		"downColour",
		// 1.1.0 part C: the twenty-first and twenty-second keys - whether the Net Worth History chart is drawn in one
		// colour, and which. VISIBLE on the page, and the menu's "Single chart colour" row and its swatch.
		"singleChartColour",
		"chartColour",
		// 1.1.0 part E: the twenty-third key - whether the sidebar hides every gp amount and item quantity (the eye on
		// the hero card). VISIBLE on the page.
		"hideAmounts",
		// 1.1.0 part G: the twenty-fourth key - whether the Items list shows its alch rows (the tick in the List options
		// menu at the end of the search box). VISIBLE on the page.
		"showAlchRows",
		// 1.1.0 part J: the twenty-fifth and twenty-sixth keys - the rise and the fall the colour presets' Slot 1
		// holds. HIDDEN: the menu's "Save current colours to Slot 1" row writes them.
		"slotUpColour",
		"slotDownColour",
		// Release 1.2.1: the three HIDDEN change settings of the List options menu - how big the gp change and the percentage
		// change are drawn on an Items row, and how bright the gp change is. The menu's two bars and its box are the controls.
		"gpChangeSize",
		"pctChangeSize",
		"gpBrightness",
		// Release 1.2.1 part 2: the Net Worth History tab's own twins of the three, and the range its chart was left on.
		"historyGpChangeSize",
		"historyPctChangeSize",
		"historyGpOpacity",
		"historyRange",
		// Release 1.2.4: the bonds switch, the sixth field of the same ViewOptions and the thirty-third key - VISIBLE on the page,
		// at position 14, directly after the Grand Exchange switch; every later item moved one place down.
		"countBonds",
		// Release 1.4.0: the sidebar button's picture, the last item on the page and the thirty-fourth key.
		"sidebarIcon"
	);

	/** Every zero-argument {@code @ConfigItem} method visible on the interface, inherited ones included. */
	private static List<Method> itemMethods()
	{
		final List<Method> methods = new ArrayList<>();
		for (Method m : BankPriceMovementConfig.class.getMethods())
		{
			if (m.getParameterCount() == 0 && m.isAnnotationPresent(ConfigItem.class))
			{
				methods.add(m);
			}
		}
		return methods;
	}

	@Test
	public void extendsConfigDirectlyAndNothingElse()
	{
		assertEquals(
			"BankPriceMovementConfig must extend net.runelite.client.config.Config and no other interface",
			Arrays.asList(Config.class),
			Arrays.asList(BankPriceMovementConfig.class.getInterfaces()));
	}

	@Test
	public void everyItemIsDeclaredOnThisInterface()
	{
		for (Method m : itemMethods())
		{
			assertEquals(
				"inherited config items get no defaults: ConfigManager.setDefaultConfiguration uses getDeclaredMethods()",
				BankPriceMovementConfig.class,
				m.getDeclaringClass());
		}
	}

	/**
	 * The whole stored surface of the plugin in one assertion, and the place the Hub's "never rename a config key
	 * without a migration" rule is guarded: {@link #EXPECTED_KEYS} is the frozen list, so a rename shows up here as
	 * two failures at once (the old spelling missing, the new one unexpected) rather than as a silently discarded
	 * setting on every user's profile. A key ADDED must be added to the list deliberately - which is the whole of
	 * the ceremony, and the reason it is cheap enough to keep.
	 *
	 * <p>Twenty-five since release 1.2.0, which took one away and put nothing in its place: {@code showHoverText}
	 * (addendum AH) went because every hover left in the sidebar is one short line, so the hovers are always on and a
	 * switch to hide them was one setting more than the plugin needs (the user, 2026-10-08). Before it, addendum AO
	 * took {@code holdingOnRows} away (AO1) because addendum AN's three-line row prints the stack and the item both,
	 * so that switch reached nothing drawn. The hover key is swept off old profiles rather than migrated
	 * ({@link BankPriceMovementPlugin#unstickShowHoverText()}), because nothing survives it to migrate INTO; the holding
	 * key's sweep was taken out in release 1.2.2, no build the Hub served ever having stored it.
	 */
	@Test
	public void declaresExactlyTheExpectedItems()
	{
		final List<Method> methods = itemMethods();
		final Set<String> keys = new TreeSet<>();
		for (Method m : methods)
		{
			keys.add(m.getAnnotation(ConfigItem.class).keyName());
		}
		assertEquals("unexpected set of config keys", new TreeSet<>(EXPECTED_KEYS), keys);
		// Twenty-eight: addendum AU's "view" (the last tab used) was deleted before it shipped and "startTab" (the
		// player's choice) took its place; 1.0.9 part 3's "countGrandExchange" sits at position 13, 1.0.9 part 5's
		// hidden "includeLegacyHistory" at 16, 1.1.0 part B's "upColour" and "downColour" at 17 and 18, part C's
		// "singleChartColour" and "chartColour" at 19 and 20, part E's "hideAmounts" at 21, part G's "showAlchRows" at 22
		// and part J's "slotUpColour" and "slotDownColour" at 23 and 24. Release 1.2.0 took "showHoverText" out from
		// between the Grand Exchange switch and "livePrices", and everything from "livePrices" down moved up by one. Release
		// 1.2.1 added the three hidden change settings "gpChangeSize", "pctChangeSize" and "gpBrightness" at 25 to 27.
		// Release 1.2.1 part 2 added the History tab's three change settings and the chart's range at 28 to 31.
		// Release 1.2.2 part 4's marker "opacity69Done" is no item at all (verification fix): a declared item is written back by
		// RuneLite's own Reset, which would re-arm the one-time opacity move.
		// Release 1.2.4 added "countBonds" at 14, after the Grand Exchange switch, and moved every later item one place down.
		assertEquals("unexpected number of config items", 34, methods.size());
	}

	/**
	 * Two keys may never share a spelling (a rename is a discarded setting) and two items may never share a
	 * position, because RuneLite sorts the page on it and a tie is drawn in whatever order reflection answers in.
	 *
	 * <p>The positions also have to run 0, 1, 2 ... with no gap, which is worth pinning since addendum AO line
	 * AO1: it is the first change that ever DELETED an item from the middle of the page, and the cheap version
	 * of that change - leave the hole where {@code holdingOnRows} was - is exactly the one nobody would notice by
	 * reading the interface. Positions are not frozen the way keys are, so renumbering is allowed and leaving a
	 * hole is the thing being ruled out.
	 */
	@Test
	public void keyNamesAndPositionsAreUniqueAndRunFromZeroWithNoGap()
	{
		final Set<String> keys = new HashSet<>();
		final Set<Integer> positions = new HashSet<>();
		for (Method m : itemMethods())
		{
			final ConfigItem item = m.getAnnotation(ConfigItem.class);
			assertTrue("duplicate keyName: " + item.keyName(), keys.add(item.keyName()));
			assertTrue("duplicate position " + item.position() + " on " + item.keyName(),
				positions.add(item.position()));
		}
		for (int position = 0; position < positions.size(); position++)
		{
			assertTrue("no config item sits at position " + position + ", so the settings page has a gap in it",
				positions.contains(position));
		}
	}

	@Test
	public void everyItemHasADefaultBody()
	{
		for (Method m : itemMethods())
		{
			assertTrue(
				m.getName() + " has no default body, so ConfigManager stores no default for it",
				m.isDefault());
		}
	}

	@Test
	public void configGroupMatchesTheConstant()
	{
		final ConfigGroup group = BankPriceMovementConfig.class.getAnnotation(ConfigGroup.class);
		assertNotNull("BankPriceMovementConfig is missing @ConfigGroup", group);
		assertEquals(BankPriceMovementConfig.GROUP, group.value());
		// The group is written into every stored key and into the ConfigChanged gate: freezing it here means a
		// rename cannot slip through and silently discard every user's settings.
		assertEquals("bankpricemovement", BankPriceMovementConfig.GROUP);
	}

	/**
	 * The five FILTER defaults are {@link RowFilter#DEFAULT}: the sidebar with nothing stored yet and the
	 * config panel with nothing stored yet have to agree, or the first {@code ConfigChanged} would move the
	 * list. The last three items are not part of the filter at all (O2) and are checked below.
	 */
	@Test
	public void theDefaultsAreTheDefaultFilter()
	{
		final BankPriceMovementConfig config = new BankPriceMovementConfig()
		{
		};
		assertEquals(0, config.gpMin());
		assertEquals(0, config.gpMax());
		assertEquals(SortMode.PERCENT_MOVE, config.sortMode());
		assertTrue("biggest first is the default direction", config.sortDescending());
		// Addendum K4: one DAY, not the old 24h trade bucket. The guide table was republished about once a day then
		// (several times a day since 30 Sep 2026), so anything shorter would put both ends of the window on the same
		// revision and read 0 % everywhere.
		assertEquals(MovementWindow.DEFAULT, config.window());
		assertEquals(MovementWindow.D1, config.window());

		assertEquals(RowFilter.DEFAULT, new RowFilter(config.gpMin(), config.gpMax(), config.sortMode(),
			config.sortDescending(), config.window()));
	}

	/**
	 * The stored form of the window is the constant's {@code name()}, and that is what the K9 guard in
	 * {@link BankPriceMovementPlugin#unstickWindow()} matches against: "D1", never the "1d" the chip shows.
	 * {@code ConfigManager.objectToString} writes {@code ((Enum) object).name()} (ConfigManager.java:1281)
	 * and {@code stringToObject} reads it back with {@code Enum.valueOf} (ConfigManager.java:1204-1207), so a
	 * {@code toString()} that answers the label - which {@link MovementWindow} deliberately does, for the
	 * config panel's combo box - must not be mistaken for the stored spelling.
	 */
	@Test
	public void theWindowIsStoredUnderItsConstantNameNotItsLabel()
	{
		for (MovementWindow w : MovementWindow.values())
		{
			assertEquals(w, Enum.valueOf(MovementWindow.class, w.name()));
			assertEquals("the combo box shows the label", w.label(), w.toString());
		}
		assertEquals("D1", MovementWindow.DEFAULT.name());
	}

	/**
	 * Addendum O line O2: every one of the card's three figures is SHOWN on a fresh profile - the switches are
	 * a way to take something away, so a user who never opens them sees the card addendum M built - and none of
	 * the three is a filter field, so the default filter is unchanged by their arrival (they are a re-render,
	 * never a refetch).
	 */
	@Test
	public void theThreeCardSwitchesDefaultToShownAndAreNotPartOfTheFilter()
	{
		final BankPriceMovementConfig config = new BankPriceMovementConfig()
		{
		};
		assertTrue("the bank total is shown by default", config.showBankValue());
		assertTrue("so is its gp move", config.showBankMoveGp());
		assertTrue("and so is its percentage", config.showBankMovePct());
		assertEquals(HeroVisibility.ALL, HeroVisibility.of(config.showBankValue(), config.showBankMoveGp(),
			config.showBankMovePct()));
		assertEquals(RowFilter.DEFAULT, new RowFilter(config.gpMin(), config.gpMax(), config.sortMode(),
			config.sortDescending(), config.window()));
	}

	/**
	 * Addendum Q line Q3: the gear menu's switches open on {@link ViewOptions#DEFAULT} - cash counted (it always
	 * was, addendum P) and untradeables left out - so a user who never opens the gear sees exactly the sidebar
	 * addendum P shipped. Neither is a {@link RowFilter} field: they change what the figures MEAN rather than
	 * which rows the band and the ordering select.
	 *
	 * <p>Q3 brought a THIRD, {@code holdingOnRows}, which changed only what a row printed - and that is exactly
	 * why addendum AO line AO1 could delete it once addendum AN's row printed both readings at once. The Q3
	 * default it used to assert here ("a row prints the unit price until the user asks for the holding") is not
	 * a thing a fresh profile can be asked any more; {@link #theHoldingSwitchIsGone()} guards the absence
	 * instead.
	 */
	@Test
	public void theTwoSurvivingViewSwitchesDefaultToTheDefaultViewOptions()
	{
		final BankPriceMovementConfig config = new BankPriceMovementConfig()
		{
		};
		assertTrue("coins and platinum count in the bank value on a fresh profile", config.countCash());
		assertFalse("untradeables are left out until the user asks for them", config.countUntradeables());
		assertEquals(ViewOptions.DEFAULT, optionsOf(config));
		assertEquals(RowFilter.DEFAULT, new RowFilter(config.gpMin(), config.gpMax(), config.sortMode(),
			config.sortDescending(), config.window()));
	}

	/**
	 * Q2/Q3, in the words addendum Y line Y4 gave them: the gear menu's check items and RuneLite's settings
	 * page are the same switch, so they are read in the same words - the menu item IS the config item's
	 * {@code name}, and the description is the sentence that explains it. The words are pinned here because
	 * they are the whole of what a user has to go on, and because the menu builds its labels from these
	 * phrases. Y4 rewrote all three of them - the cash switch, the untradeables switch and the row switch each
	 * lost a verb only this plugin used ("Count ...", "Show holding value ...") for a word a player would reach
	 * for - and left every stored KEY where it was, which is the half that must never move: a renamed key
	 * discards the setting.
	 *
	 * <p>Two of the three are left. "Show stack value on rows" ({@code holdingOnRows}) was deleted whole by
	 * addendum AO line AO1, so the words Y4 chose for it are history and are not pinned anywhere any more; the
	 * positions of these two did not move with it, because it sat BELOW them.
	 */
	@Test
	public void theViewSwitchesAreNamedAsTheGearMenuNamesThem()
	{
		final ConfigItem cash = item("countCash");
		assertEquals("Include coins and platinum tokens", cash.name());
		assertEquals("Coins and platinum tokens (1,000 gp each) count in the bank value", cash.description());
		assertEquals(10, cash.position());

		// Addendum AV renamed the untradeables switch in the user's words - it reaches the alch-only ones alone -
		// and left its key, its default and its position where they were.
		final ConfigItem untradeables = item("countUntradeables");
		assertEquals("Include alch-only untradeables", untradeables.name());
		assertEquals("Counts untradeables with no tradeable parts, at alch value.", untradeables.description());
		assertEquals(11, untradeables.position());
	}

	/**
	 * Y1: the key it added is ON for a fresh profile - a "bank value" that ignored the gear the player is
	 * standing in is not the figure they mean - and it is the FOURTH field of {@link ViewOptions} since addendum
	 * AO line AO1 took {@code holdingOnRows} out from above it (it landed as the fifth). Never a
	 * {@link RowFilter} field: it changes what a stack's quantity IS and which stacks are rows at all, not
	 * which of them the band and the ordering select.
	 */
	@Test
	public void theCarriedSwitchDefaultsToOnAndIsTheFourthViewOption()
	{
		final BankPriceMovementConfig config = new BankPriceMovementConfig()
		{
		};
		assertTrue("the inventory and the worn gear count on a fresh profile (Y1)", config.countInventory());
		assertEquals(ViewOptions.DEFAULT, optionsOf(config));
		assertTrue("and DEFAULT carries it", ViewOptions.DEFAULT.countInventory());
		assertEquals(RowFilter.DEFAULT, new RowFilter(config.gpMin(), config.gpMax(), config.sortMode(),
			config.sortDescending(), config.window()));
	}

	/**
	 * Y1's exact words, and the one description in the group that has to say WHEN: the two containers are read
	 * at exactly two moments (a bank visit and Refresh, Y2), so a user who eats a shark and watches the row
	 * sit still has been told why before they ask. Its position puts it directly after "Include untradeable
	 * items", which is where the gear menu lists it.
	 */
	@Test
	public void theCarriedSwitchIsNamedAsTheGearMenuNamesIt()
	{
		final ConfigItem carried = item("countInventory");
		assertEquals("Include inventory and worn items", carried.name());
		assertEquals("Items in your inventory and worn items count in the bank value and are listed with the bank's"
			+ " stacks. They are read when you close the bank or press Refresh.", carried.description());
		assertEquals(12, carried.position());
	}

	/**
	 * 1.0.9 part 3: the Grand Exchange switch - its key, its words, its default (ON, like the carried switch it sits
	 * beside) and its position, directly after "Include inventory and worn items" and pushing the three below it down
	 * by one. The description says WHEN the offers are read, because an offer that fills with the bank closed shows
	 * at the next read and not at once.
	 */
	@Test
	public void theGrandExchangeSwitchSitsDirectlyAfterTheCarriedOne()
	{
		final ConfigItem offers = item("countGrandExchange");
		assertEquals("Include Grand Exchange offers", offers.name());
		assertEquals(BankPriceMovementPanel.COUNT_GRAND_EXCHANGE_TEXT, offers.name());
		assertEquals("Items in your Grand Exchange offers, and the coins committed to them or waiting to be collected,"
			+ " count in the bank value and are listed with the bank's stacks. They are read when you close the bank"
			+ " or press Refresh.", offers.description());
		assertEquals(13, offers.position());
		assertEquals(12, item("countInventory").position());
		assertEquals(15, item("livePrices").position());
		assertEquals(16, item("startTab").position());
		final BankPriceMovementConfig config = new BankPriceMovementConfig() {};
		assertTrue("on for a fresh profile", config.countGrandExchange());
		assertTrue("and DEFAULT carries it", ViewOptions.DEFAULT.countGrandExchange());
		assertEquals(ViewOptions.DEFAULT, optionsOf(config));
	}

	/**
	 * Y4 as one list: the entries of the gear menu in the order it draws them, minus the Refresh item, the preset
	 * boxes, "Reset to default" and the OK button (which are the panel's, not config keys). The user asked for
	 * "more layman names" and agreed these, so they are pinned in one place as well as beside their own items - a
	 * rename here is a user-visible change and has to be a deliberate one.
	 *
	 * <p>Addendum AH added an eighth, in the same plain voice: "Show hover text", drawn in the row above the bottom
	 * [Reset to default][OK] row. Release 1.2.0 deleted it (the user, 2026-10-08): every hover left in the sidebar is
	 * one short line, so the hovers are always on and there is no switch for them - the guard that keeps it gone is
	 * {@link #theHoverTextSwitchIsGoneFromTheConfig()}.
	 *
	 * <p>Nine became EIGHT with addendum AO line AO1 - "Show stack value on rows" is gone from the menu and from the
	 * settings page both - and EIGHT became SEVEN with release 1.2.0, so the list here is one shorter again and the
	 * menu's view group ends on "Include inventory and worn items" (and the Grand Exchange switch after it, which this
	 * list does not carry).
	 */
	@Test
	public void theGearMenusSevenConfigItemsReadInTheWordsOfAddendumY()
	{
		assertEquals("Show bank value", item("showBankValue").name());
		assertEquals("Show change in gp", item("showBankMoveGp").name());
		assertEquals("Show change in %", item("showBankMovePct").name());
		assertEquals("Use live prices", item("livePrices").name());
		assertEquals("Include coins and platinum tokens", item("countCash").name());
		assertEquals("Include alch-only untradeables", item("countUntradeables").name());
		assertEquals("Include inventory and worn items", item("countInventory").name());
	}

	/**
	 * Addendum T line T1: the item it added is ON for a fresh profile, because the user chose that - "for the
	 * current 24 hour window if its accurate we should use live prices" - and because the switch only ever
	 * REPLACES a guide price where an item passed all three liquidity checks, so a default-on profile still shows
	 * the guide figure for everything thin. It is the THIRD field of {@link ViewOptions} since addendum AO
	 * line AO1 took {@code holdingOnRows} out from above it (it landed as the fourth), and not a
	 * {@link RowFilter} field: it changes what a figure IS, never which rows the band and the ordering select.
	 */
	@Test
	public void theLivePricesSwitchDefaultsToOnAndIsTheThirdViewOption()
	{
		final BankPriceMovementConfig config = new BankPriceMovementConfig()
		{
		};
		assertTrue("live prices are on for a fresh profile (T1)", config.livePrices());
		assertEquals(ViewOptions.DEFAULT, optionsOf(config));
		assertTrue("and DEFAULT carries it", ViewOptions.DEFAULT.livePrices());
		assertEquals(RowFilter.DEFAULT, new RowFilter(config.gpMin(), config.gpMax(), config.sortMode(),
			config.sortDescending(), config.window()));
	}

	/**
	 * T1's exact words. The gear menu's first check item in its last group and RuneLite's settings page are the
	 * same switch, so they are read in the same sentence, and the sentence is pinned here because it is the whole
	 * of what a user has to go on when deciding whether to leave it on: it says what qualifies ("actively traded")
	 * and what happens to everything else ("thin items keep the guide price"), with no jargon in between.
	 * The name is the one addendum Y line Y4 gave it ("Live prices" read as a heading rather than as a switch).
	 *
	 * <p><b>Its position is 14.</b> It was the LAST item on the settings page from addendum T until addendum AU
	 * appended {@code view} under it (amendment 9.15) - addendum AH inserted {@code showHoverText} above it and
	 * pushed it down, exactly as Z and AA renumbered the items below them; addendum AI took that item away and AJ put
	 * it back in the same slot; addendum AO deleted {@code holdingOnRows} from above both and moved this one back up;
	 * 1.0.9 part 3 put the Grand Exchange switch above it and moved it down to 15; release 1.2.0 deleted
	 * {@code showHoverText} for good, and it is 14 again, directly after the Grand Exchange switch. Positions are not
	 * frozen and keys are, so this assertion is about the ORDER a reader meets the page in and about nothing stored.
	 */
	@Test
	public void theLivePricesSwitchIsNamedAsTheGearMenuNamesIt()
	{
		final ConfigItem live = item("livePrices");
		assertEquals("Use live prices", live.name());
		assertEquals("Actively traded items are priced from the last 24 hours of trades; a word under the percentage says"
			+ " why a figure is uncertain. Items with no trades keep the guide price", live.description());
		assertEquals(15, live.position());
		// Only addendum AU's startTab (15), 1.0.9 part 5's hidden includeLegacyHistory (16), 1.1.0 part B's two colours
		// (17 and 18), part C's chart switch and colour (19 and 20), part E's hideAmounts (21), part G's showAlchRows (22),
		// part J's two hidden slot colours (23 and 24), release 1.2.1's three hidden change settings (25 to 27), its part 2's four
		// (28 to 31) sit below it.
		for (Method m : itemMethods())
		{
			final ConfigItem other = m.getAnnotation(ConfigItem.class);
			assertTrue("\"" + other.name() + "\" is drawn below the change settings",
				other.position() <= item("historyRange").position() || other.keyName().equals("sidebarIcon"));
			assertTrue("\"" + other.name() + "\" is below livePrices but is not one of the last ten",
				other.position() <= live.position() || other.keyName().equals("startTab")
					|| other.keyName().equals("includeLegacyHistory") || other.keyName().equals("upColour")
					|| other.keyName().equals("downColour") || other.keyName().equals("singleChartColour")
					|| other.keyName().equals("chartColour") || other.keyName().equals("hideAmounts")
					|| other.keyName().equals("showAlchRows") || other.keyName().equals("slotUpColour")
					|| other.keyName().equals("slotDownColour") || isChangeKey(other.keyName())
					|| other.keyName().equals("countBonds") || other.keyName().equals("sidebarIcon"));
		}
		assertEquals(16, item("startTab").position());
		assertEquals(17, item("includeLegacyHistory").position());
		assertEquals(18, item("upColour").position());
		assertEquals(19, item("downColour").position());
		assertEquals(20, item("singleChartColour").position());
		assertEquals(21, item("chartColour").position());
		assertEquals(22, item("hideAmounts").position());
		assertEquals(23, item("showAlchRows").position());
		assertEquals(24, item("slotUpColour").position());
		assertEquals(25, item("slotDownColour").position());
		assertEquals(26, item("gpChangeSize").position());
		assertEquals(27, item("pctChangeSize").position());
		assertEquals(28, item("gpBrightness").position());
		assertEquals(29, item("historyGpChangeSize").position());
		assertEquals(30, item("historyPctChangeSize").position());
		assertEquals(31, item("historyGpOpacity").position());
		assertEquals(32, item("historyRange").position());
		assertEquals("release 1.4.0: the last item", 33, item("sidebarIcon").position());
		assertEquals("release 1.2.4: the bonds switch sits directly after the Grand Exchange switch", 14, item("countBonds").position());
	}

	/**
	 * Release 1.2.4: the bonds switch - its key, its words, its default (ON), its place on the page (visible, last) and the
	 * fact that it rides the same ViewOptions as the five before it.
	 */
	@Test
	public void theBondsSwitchIsNamedDefaultedAndVisible()
	{
		final ConfigItem bonds = item("countBonds");
		assertEquals("Include bonds", bonds.name());
		assertEquals(BankPriceMovementPanel.COUNT_BONDS_TEXT, bonds.name());
		assertFalse("listed on the settings page", bonds.hidden());
		assertEquals(BankPriceMovementPlugin.COUNT_BONDS_KEY, bonds.keyName());
		assertTrue("on for a fresh profile", new BankPriceMovementConfig() {}.countBonds());
		assertTrue("and DEFAULT carries it", ViewOptions.DEFAULT.countBonds());
		assertEquals(ViewOptions.DEFAULT, optionsOf(new BankPriceMovementConfig() {}));
	}

	/**
	 * Addendum AU: the sidebar always opens on Items, so there is NO "view" config item; the two labels are what the
	 * toggle prints, and the constant names stay identifiers.
	 */
	@Test
	public void thereIsNoViewItemAndTheLabelsAreTheTogglesWords()
	{
		assertFalse("the sidebar always opens on Items - no setting", EXPECTED_KEYS.contains("view"));
		for (Method m : itemMethods())
		{
			assertFalse("view", m.getAnnotation(ConfigItem.class).keyName().equals("view"));
		}
		assertEquals("Items", SidebarView.ITEMS.toString());
		assertEquals("Net Worth History", SidebarView.HISTORY.toString());
		assertEquals("the identifiers", Arrays.asList("ITEMS", "HISTORY"),
			Arrays.asList(SidebarView.ITEMS.name(), SidebarView.HISTORY.name()));
	}

	/**
	 * Release 1.2.0: addendum AH's "Show hover text" is GONE from the config. The user (2026-10-08) retired the switch
	 * because every hover left in the sidebar is one short line, so the hovers are always on. The guard has three legs,
	 * because each is a way the item could come back by a careless merge: the key is not declared, no item on the page
	 * is called by the old name, and no method of the interface is.
	 *
	 * <p>The stored key is not forgotten by the plugin: {@link BankPriceMovementPlugin#unstickShowHoverText()} sweeps a
	 * profile's old value at start-up, and the wiring tests pin that.
	 */
	@Test
	public void theHoverTextSwitchIsGoneFromTheConfig()
	{
		assertFalse("the key is not one of the frozen list", EXPECTED_KEYS.contains("showHoverText"));
		for (Method m : itemMethods())
		{
			final ConfigItem item = m.getAnnotation(ConfigItem.class);
			assertFalse("no item is keyed showHoverText", item.keyName().equals("showHoverText"));
			assertFalse("no item carries the old name", item.name().equals("Show hover text"));
			assertFalse("nor its description", item.description().startsWith("Show hover text"));
		}
		for (Method m : BankPriceMovementConfig.class.getMethods())
		{
			assertFalse("no method of the interface is called showHoverText", m.getName().equals("showHoverText"));
		}
		assertEquals("the swept key keeps its old spelling as a constant for the sweep alone", "showHoverText",
			BankPriceMovementPlugin.LEGACY_SHOW_HOVER_TEXT_KEY);
		assertFalse("and it is no longer one of the option road's keys",
			BankPriceMovementPlugin.isOptionKey(BankPriceMovementPlugin.LEGACY_SHOW_HOVER_TEXT_KEY));
	}

	/**
	 * Z1: the fourteenth key holds the three quick bands as one line, and a fresh profile stores exactly the trio
	 * the fold has drawn since addendum N - which is what makes the default sidebar byte-identical to addendum W's
	 * (Z5). The literal in the interface and {@link BandPresets#DEFAULT} are pinned to each other here, because
	 * they are written in two places and only this test can see both: the interface body is what
	 * {@code ConfigManager} stores, and {@code BandPresets.DEFAULT} is what "Reset to default" and an unreadable
	 * line fall back to.
	 */
	@Test
	public void thePricePresetsDefaultToTheThreeBandsTheFoldHasAlwaysDrawn()
	{
		final BankPriceMovementConfig config = new BankPriceMovementConfig()
		{
		};
		assertEquals("100k, 1m, 10m", config.bandPresets());
		assertEquals("the stored default is the value's own text", BandPresets.DEFAULT.format(),
			config.bandPresets());
		assertEquals("and it reads back as the default trio", BandPresets.DEFAULT,
			BandPresets.parse(config.bandPresets()));
		// Not a filter field: the chips APPLY a band, they are not one, so a fresh profile's filter is untouched
		// by their arrival (Z1).
		assertEquals(RowFilter.DEFAULT, new RowFilter(config.gpMin(), config.gpMax(), config.sortMode(),
			config.sortDescending(), config.window()));
	}

	/**
	 * Z1's exact words as addendum AB line AB3 left them, and the one item on this page whose value a user types in
	 * full: the name is the grey label the gear menu's box row carries ("Preset price ranges" - the user's own
	 * words, and the pin that keeps the two places from drifting apart) and the description is
	 * the whole of the rule - three bands, in shorthand, smallest first - with an example of a line that obeys it,
	 * because there is no dropdown and no tick here to show the shape. The KEY is untouched by the rename, so a
	 * profile that stored a trio before it keeps it. Position 2 puts the item directly after "Max unit price (gp)",
	 * which is the pair it belongs to.
	 *
	 * <p>It has been renamed twice and the description not at all, which is the shape of both changes: Z7 and AB3
	 * are the user reading the CAPTION over three boxes and asking for fewer words each time ("Also change the
	 * wording from 'Quick price filter presets' to 'Preset price ranges'",
	 * {@code docs/bank-price-movement-addendum-AB-2026-09-13.md}), while the sentence under it - the rule - was
	 * right the first time.
	 */
	@Test
	public void thePricePresetsItemIsNamedAndDescribedAsAddendumZWroteIt()
	{
		final ConfigItem presets = item("bandPresets");
		assertEquals("Preset price ranges", presets.name());
		assertEquals("the settings page and the gear menu name it with one string (Z7, AB3)",
			BankPriceMovementPanel.PRESETS_TEXT, presets.name());
		assertEquals("The three quick bands under the band button, in gp shorthand and smallest first -"
			+ " for example 1m, 10m, 100m.", presets.description());
		assertEquals(2, presets.position());
	}

	/**
	 * AA1: the fifteenth key opens the fold on a fresh profile, which is the whole of the user's request - the
	 * three quick bands became editable one wave ago, and a control that starts folded away is a control nobody
	 * finds ("can you by default have 'All items' expanded too so the user can see the quick price presets on the
	 * main tab? ... currently it starts minimized").
	 *
	 * <p>It is not a {@link RowFilter} field and never could be: the fold is where a band is TYPED, so opening or
	 * closing it moves no row - {@code gpMin} and {@code gpMax} keep whatever was last applied, and a closed fold
	 * still filters. Nor is it a {@link ViewOptions} field: no figure is recomputed for it.
	 */
	@Test
	public void theFoldOpensByDefaultAndIsNeitherAFilterFieldNorAViewOption()
	{
		final BankPriceMovementConfig config = new BankPriceMovementConfig()
		{
		};
		assertTrue("the price fold is open on a fresh profile (AA1)", config.foldOpen());
		assertEquals(RowFilter.DEFAULT, new RowFilter(config.gpMin(), config.gpMax(), config.sortMode(),
			config.sortDescending(), config.window()));
		assertEquals(ViewOptions.DEFAULT, optionsOf(config));
	}

	/**
	 * AA1's exact words, in the nouns addendum AB line AB3 chose. The settings page is the ONLY place this switch
	 * is named - the sidebar's own way to it is the band button, which carries no label for the fold - so the name
	 * says what is shown ("Show preset price ranges") and the description says both halves: what stays open, and
	 * the gesture that closes it. It borrows the name of the item above it on purpose: AB3 renamed those three
	 * boxes and this row is the one that uncovers them, so the two rows a reader meets together name one thing.
	 * Position 3 puts it directly after "Preset price ranges", the item whose three bands it decides the
	 * visibility of.
	 */
	@Test
	public void theFoldItemIsNamedAndDescribedAsAddendumAaWroteIt()
	{
		final ConfigItem fold = item("foldOpen");
		assertEquals("Show preset price ranges", fold.name());
		assertEquals("Keep the preset price ranges and the Min / Max fields open under the sort button."
			+ " Clicking the band button folds them away or back.", fold.description());
		assertEquals("the row and the row it uncovers name one thing (AB3)",
			BankPriceMovementPanel.PRESETS_TEXT, item("bandPresets").name());
		assertTrue("...and this one says SHOW of those ranges",
			fold.name().startsWith("Show ") && fold.name().endsWith("price ranges"));
		assertEquals(3, fold.position());
		// Directly after the presets it uncovers, and directly before the sort column - the pair a reader meets
		// them as on the settings page.
		assertEquals(2, item("bandPresets").position());
		assertEquals(4, item("sortMode").position());
	}

	/**
	 * The five view switches read off a config, in the order and arity
	 * {@code BankPriceMovementPlugin.optionsFromConfig()} reads them - which is the point of doing it here rather
	 * than writing the constructor out in each test: five booleans in a row are five chances to pin the wrong
	 * round trip, and addendum AO line AO1 removed a field from the MIDDLE of that list, where a stale call
	 * would still have compiled.
	 */
	private static ViewOptions optionsOf(BankPriceMovementConfig config)
	{
		return new ViewOptions(config.countCash(), config.countUntradeables(), config.livePrices(),
			config.countInventory(), config.countGrandExchange(), config.countBonds());
	}

	/** The {@code @ConfigItem} of one stored key, by name; fails rather than returning null when it is gone. */
	/**
	 * 1.0.9 part 5: the eighteenth item - its key, its words, its position (16, the last on the page), its default
	 * (off: the days before 1.0.9 stay hidden until the reader asks) and the one thing no other item here is: HIDDEN,
	 * which is RuneLite's {@code ConfigItem.hidden}, so the settings page does not list it and the check item in the
	 * sidebar's settings menu (the History tab's check box until 1.1.0 part A) is the only control. Only
	 * {@code startTab} - the tab used last, hidden by 1.1.0 part A - is hidden besides it.
	 */
	@Test
	public void theIncludeLegacyItemIsHiddenOffAndTheLastHiddenOne()
	{
		final ConfigItem legacy = item("includeLegacyHistory");
		assertEquals("Include days before v1.0.9", legacy.name());
		assertEquals(BankPriceMovementPanel.LEGACY_TEXT, legacy.name());
		assertEquals("Show net worth readings recorded before v1.0.9 on the Net Worth History tab."
			+ " They did not count Grand Exchange offers.", legacy.description());
		assertEquals(17, legacy.position());
		assertTrue("hidden from the settings page", legacy.hidden());
		assertFalse("off for a fresh profile", new BankPriceMovementConfig() {}.includeLegacyHistory());
		assertEquals("the key the plugin's road and prefs name", BankPriceMovementPlugin.INCLUDE_LEGACY_KEY,
			legacy.keyName());
		for (Method m : itemMethods())
		{
			final ConfigItem other = m.getAnnotation(ConfigItem.class);
			if (!other.keyName().equals("includeLegacyHistory"))
			{
				// 1.1.0 part J: the two slot colours are hidden as well (the menu's save row is their only control).
				assertEquals("\"" + other.name() + "\" is listed on the settings page exactly when it is not startTab"
					+ " or a slot colour or (release 1.2.1) a change setting", other.keyName().equals("startTab")
					|| other.keyName().equals("slotUpColour") || other.keyName().equals("slotDownColour")
					|| isChangeKey(other.keyName()), other.hidden());
				// 1.1.0 parts B and C put the two colours, the chart switch and the chart colour after it: it is the last
				// of the hidden items, not the last item.
				assertTrue(other.keyName().equals("upColour") || other.keyName().equals("downColour")
					|| other.keyName().equals("singleChartColour") || other.keyName().equals("chartColour")
					|| other.keyName().equals("hideAmounts") || other.keyName().equals("showAlchRows")
					|| other.keyName().equals("slotUpColour") || other.keyName().equals("slotDownColour")
					|| isChangeKey(other.keyName()) || other.keyName().equals("countBonds")
					|| other.keyName().equals("sidebarIcon") || other.position() < legacy.position());
			}
		}
	}

	/**
	 * C1 (1.1.0 part C, default changed by part D): the two chart keys - {@code singleChartColour} (boolean, ON since part D,
	 * position 19, "Single chart colour")
	 * and {@code chartColour} (a colour, the logo gold - the 2h coin's face, 196 / 156 / 58 - position 20, "Chart colour"),
	 * both VISIBLE on the settings page, with the words the contract gives and the keys the plugin's road names.
	 */
	@Test
	public void c1_theTwoChartKeysAreNamedDefaultedAndPositionedAsTheContractSays()
	{
		final ConfigItem single = item("singleChartColour");
		assertEquals("Single chart colour", single.name());
		assertEquals(BankPriceMovementPanel.SINGLE_CHART_COLOUR_TEXT, single.name());
		assertEquals("Draw the net worth chart in one colour instead of the up and down colours.",
			single.description());
		assertEquals(20, single.position());
		assertFalse("listed on the settings page", single.hidden());
		assertTrue("on for a fresh profile (part D)", new BankPriceMovementConfig() {}.singleChartColour());
		assertEquals(BankPriceMovementPlugin.SINGLE_CHART_KEY, single.keyName());

		final ConfigItem colour = item("chartColour");
		assertEquals("Chart colour", colour.name());
		assertEquals(BankPriceMovementPanel.CHART_COLOUR_TEXT, colour.name());
		assertEquals("The net worth chart's colour while Single chart colour is on.", colour.description());
		assertEquals(21, colour.position());
		assertFalse("listed on the settings page", colour.hidden());
		assertEquals("the logo gold, the face of the 2h coin", new java.awt.Color(196, 156, 58),
			new BankPriceMovementConfig() {}.chartColour());
		assertEquals(Widgets.CHART_COLOUR_DEFAULT, new BankPriceMovementConfig() {}.chartColour());
		assertEquals(BankPriceMovementPlugin.CHART_COLOUR_KEY, colour.keyName());
	}

	/**
	 * D1 (1.1.0 part D): {@code singleChartColour} defaults to TRUE - the Net Worth History chart is the logo gold for a
	 * player who never touched the switch - while its key, name, description, position and visibility are as part C
	 * gave them, and the chart colour it draws in defaults to that gold.
	 */
	@Test
	public void d1_singleChartColourDefaultsToTrue()
	{
		assertTrue(new BankPriceMovementConfig() {}.singleChartColour());
		final ConfigItem single = item("singleChartColour");
		assertEquals("singleChartColour", single.keyName());
		assertEquals("Single chart colour", single.name());
		assertEquals("Draw the net worth chart in one colour instead of the up and down colours.",
			single.description());
		assertEquals(20, single.position());
		assertFalse(single.hidden());
		assertEquals("and the colour it draws in is the logo gold", new java.awt.Color(196, 156, 58),
			new BankPriceMovementConfig() {}.chartColour());
	}

	/**
	 * E1 (1.1.0 part E): the key {@code hideAmounts} - boolean, OFF for a fresh profile, VISIBLE on the settings page, position
	 * 21, named "Hide amounts" with the words the contract gives - and the key the plugin's road and prefs name.
	 */
	@Test
	public void e1_theHideAmountsKeyIsNamedDefaultedAndPositionedAsTheContractSays()
	{
		final ConfigItem hide = item("hideAmounts");
		assertEquals("hideAmounts", hide.keyName());
		assertEquals("Hide amounts", hide.name());
		assertEquals("Hide every gp amount and item quantity in the sidebar, keeping item names and percentages."
			+ " For streaming.", hide.description());
		assertEquals(22, hide.position());
		assertFalse("listed on the settings page", hide.hidden());
		assertFalse("off for a fresh profile", new BankPriceMovementConfig() {}.hideAmounts());
		assertEquals(Boolean.TYPE, itemMethod("hideAmounts").getReturnType());
		assertEquals("the key the plugin's road and prefs name", BankPriceMovementPlugin.HIDE_AMOUNTS_KEY,
			hide.keyName());
	}

	/**
	 * G1 (1.1.0 part G): the key {@code showAlchRows} - boolean, OFF for a fresh profile, VISIBLE on the settings page, position
	 * 22, named "Show alch-only items" with the words the contract gives - and the key the plugin's road and prefs name.
	 */
	@Test
	public void g1_theShowAlchRowsKeyIsNamedDefaultedAndPositionedAsTheContractSays()
	{
		final ConfigItem alch = item("showAlchRows");
		assertEquals("showAlchRows", alch.keyName());
		assertEquals("Show alch-only items", alch.name());
		assertEquals(BankPriceMovementPanel.SHOW_ALCH_TEXT, alch.name());
		assertEquals("Lists untradeables with no tradeable parts, at alch value. Searching finds them either way.",
			alch.description());
		assertEquals(23, alch.position());
		assertFalse("listed on the settings page", alch.hidden());
		assertFalse("off for a fresh profile", new BankPriceMovementConfig() {}.showAlchRows());
		assertEquals(Boolean.TYPE, itemMethod("showAlchRows").getReturnType());
		assertEquals("the key the plugin's road and prefs name", BankPriceMovementPlugin.SHOW_ALCH_KEY, alch.keyName());
		// The switch that decides the bank value keeps its own words: the list is a different question.
		assertEquals("Include alch-only untradeables", item("countUntradeables").name());
	}

	/**
	 * J4 (1.1.0 part J): the two keys {@code slotUpColour} and {@code slotDownColour} - colours, defaulting to Classic's pair
	 * (the built-in green and the lifted red), HIDDEN from the settings page, at positions 23 and 24 - and the keys the
	 * plugin's road and prefs name.
	 */
	@Test
	public void j4_theTwoSlotKeysAreHiddenColoursAtTwentyThreeAndTwentyFourDefaultingToClassic()
	{
		final ConfigItem up = item("slotUpColour");
		assertEquals("slotUpColour", up.keyName());
		assertEquals("Slot 1 up colour", up.name());
		assertEquals("The colour of a rise saved in the colour presets' Slot 1.", up.description());
		assertEquals(24, up.position());
		assertTrue("hidden from the settings page", up.hidden());
		assertEquals(java.awt.Color.class, itemMethod("slotUpColour").getReturnType());
		assertEquals("Classic's rise", Widgets.MOVE_UP_DEFAULT, new BankPriceMovementConfig() {}.slotUpColour());
		assertEquals(BankPriceMovementPlugin.SLOT_UP_KEY, up.keyName());

		final ConfigItem down = item("slotDownColour");
		assertEquals("slotDownColour", down.keyName());
		assertEquals("Slot 1 down colour", down.name());
		assertEquals("The colour of a fall saved in the colour presets' Slot 1.", down.description());
		assertEquals(25, down.position());
		assertTrue("hidden from the settings page", down.hidden());
		assertEquals(java.awt.Color.class, itemMethod("slotDownColour").getReturnType());
		assertEquals("Classic's fall", Widgets.MOVE_DOWN_TEXT, new BankPriceMovementConfig() {}.slotDownColour());
		assertEquals(BankPriceMovementPlugin.SLOT_DOWN_KEY, down.keyName());
		assertEquals("Classic's pair is the pair of up and down colours' own defaults",
			new BankPriceMovementConfig() {}.upColour(), new BankPriceMovementConfig() {}.slotUpColour());
		assertEquals(new BankPriceMovementConfig() {}.downColour(), new BankPriceMovementConfig() {}.slotDownColour());
	}

	/**
	 * Whether {@code key} is one of release 1.2.1's change settings (the Items three and the History four) or release 1.2.2's hidden
	 * marker of the one-time opacity move, which sits among them on the page: hidden, and after them.
	 */
	private static boolean isChangeKey(String key)
	{
		return key.equals("gpChangeSize") || key.equals("pctChangeSize") || key.equals("gpBrightness")
			|| BankPriceMovementPlugin.isHistoryKey(key) || key.equals(BankPriceMovementPlugin.OPACITY_69_DONE_KEY);
	}

	/**
	 * S1 (release 1.2.1): the three change settings - {@code gpChangeSize} and {@code pctChangeSize} (the enum
	 * {@link ChangeSize}, default Normal) and {@code gpBrightness} (an int, default 69 since release 1.2.2, 55 before it) - are
	 * HIDDEN from the settings page, at positions 25 to 27, and the keys the plugin's road and prefs name; the value the sidebar is
	 * drawn from reads them whole ({@link BankPriceMovementPlugin#changeTextFromConfig}), and a stored brightness outside 20 to 100
	 * reads as the default.
	 */
	@Test
	public void s1_theThreeChangeSettingsAreHiddenAndDefaultToNormalNormalAndSixtyNine()
	{
		final ConfigItem gp = item("gpChangeSize");
		assertEquals("GP change size", gp.name());
		assertEquals(26, gp.position());
		assertTrue("hidden from the settings page", gp.hidden());
		assertEquals(ChangeSize.class, itemMethod("gpChangeSize").getReturnType());
		assertEquals(ChangeSize.NORMAL, new BankPriceMovementConfig() {}.gpChangeSize());
		assertEquals(BankPriceMovementPlugin.GP_SIZE_KEY, gp.keyName());

		final ConfigItem pct = item("pctChangeSize");
		assertEquals("Percent change size", pct.name());
		assertEquals(27, pct.position());
		assertTrue("hidden from the settings page", pct.hidden());
		assertEquals(ChangeSize.class, itemMethod("pctChangeSize").getReturnType());
		assertEquals(ChangeSize.NORMAL, new BankPriceMovementConfig() {}.pctChangeSize());
		assertEquals(BankPriceMovementPlugin.PCT_SIZE_KEY, pct.keyName());

		final ConfigItem bright = item("gpBrightness");
		assertEquals("GP change opacity", bright.name());
		assertEquals(28, bright.position());
		assertTrue("hidden from the settings page", bright.hidden());
		assertEquals(Integer.TYPE, itemMethod("gpBrightness").getReturnType());
		assertEquals("release 1.2.2: 69 for everyone", 69, new BankPriceMovementConfig() {}.gpBrightness());
		assertEquals(69, ChangeText.DEFAULT_BRIGHTNESS);
		assertEquals(BankPriceMovementPlugin.GP_BRIGHTNESS_KEY, bright.keyName());

		assertEquals("the defaults are the rows as they were drawn", ChangeText.DEFAULT,
			ChangeText.of(new BankPriceMovementConfig() {}.gpChangeSize(), new BankPriceMovementConfig() {}.pctChangeSize(),
				new BankPriceMovementConfig() {}.gpBrightness()));
		// Each key has its own enum constants for RuneLite's config manager to parse a stored name back through.
		assertEquals(Arrays.asList("SMALL", "NORMAL", "LARGE", "LARGEST"), Arrays.asList(
			ChangeSize.SMALL.name(), ChangeSize.NORMAL.name(), ChangeSize.LARGE.name(), ChangeSize.LARGEST.name()));
		assertTrue(BankPriceMovementPlugin.isChangeTextKey("gpChangeSize"));
		assertTrue(BankPriceMovementPlugin.isChangeTextKey("pctChangeSize"));
		assertTrue(BankPriceMovementPlugin.isChangeTextKey("gpBrightness"));
		assertFalse(BankPriceMovementPlugin.isChangeTextKey("upColour"));
	}

	/**
	 * P2 and P3 (release 1.2.1 part 2): the History tab's three change settings are the Items keys' twins - the same types and
	 * defaults (Normal, Normal, 69), hidden, at positions 28 to 30 - and {@code historyRange} is a hidden String that is empty
	 * ("nothing stored": the card's window picks the range) until the chart's range is stored as one of the four labels. The plugin's
	 * road names all four keys, and reads a stored word that is not a label as nothing.
	 */
	@Test
	public void p2_theHistoryChangeSettingsAndRangeAreHiddenTwinsWithTheirDefaults()
	{
		final ConfigItem gp = item("historyGpChangeSize");
		assertEquals("History GP change size", gp.name());
		assertTrue(gp.hidden());
		assertEquals(ChangeSize.class, itemMethod("historyGpChangeSize").getReturnType());
		assertEquals(ChangeSize.NORMAL, new BankPriceMovementConfig() {}.historyGpChangeSize());
		final ConfigItem pct = item("historyPctChangeSize");
		assertEquals("History percent change size", pct.name());
		assertTrue(pct.hidden());
		assertEquals(ChangeSize.class, itemMethod("historyPctChangeSize").getReturnType());
		assertEquals(ChangeSize.NORMAL, new BankPriceMovementConfig() {}.historyPctChangeSize());
		final ConfigItem opacity = item("historyGpOpacity");
		assertEquals("History GP change opacity", opacity.name());
		assertTrue(opacity.hidden());
		assertEquals(Integer.TYPE, itemMethod("historyGpOpacity").getReturnType());
		assertEquals("History starts at 69, as Items does", 69, new BankPriceMovementConfig() {}.historyGpOpacity());
		final ConfigItem range = item("historyRange");
		assertEquals("History chart range", range.name());
		assertTrue(range.hidden());
		assertEquals(String.class, itemMethod("historyRange").getReturnType());
		assertEquals("empty is nothing stored", "", new BankPriceMovementConfig() {}.historyRange());
		assertEquals(BankPriceMovementPlugin.HISTORY_GP_SIZE_KEY, gp.keyName());
		assertEquals(BankPriceMovementPlugin.HISTORY_PCT_SIZE_KEY, pct.keyName());
		assertEquals(BankPriceMovementPlugin.HISTORY_GP_OPACITY_KEY, opacity.keyName());
		assertEquals(BankPriceMovementPlugin.HISTORY_RANGE_KEY, range.keyName());
		for (String key : new String[]{"historyGpChangeSize", "historyPctChangeSize", "historyGpOpacity", "historyRange"})
		{
			assertTrue(key, BankPriceMovementPlugin.isHistoryKey(key));
			assertFalse("the Items road does not take " + key, BankPriceMovementPlugin.isChangeTextKey(key));
		}
		assertFalse(BankPriceMovementPlugin.isHistoryKey("gpChangeSize"));
		assertFalse(BankPriceMovementPlugin.isHistoryKey("gpBrightness"));
		assertEquals(BankHistoryRange.D30, BankHistoryRange.parse("30d"));
		assertEquals(BankHistoryRange.ALL, BankHistoryRange.parse(" ALL "));
		assertNull("nothing stored", BankHistoryRange.parse(""));
		assertNull("a word that is no range", BankHistoryRange.parse("1y"));
		assertNull(BankHistoryRange.parse(null));
	}

	/**
	 * Release 1.2.2 part 4 (R2), verification fix: {@code opacity69Done}, the marker of the one-time move of a stored opacity of 55 to the
	 * new default of 69, is a RAW key and no {@code @ConfigItem} - RuneLite's own Reset on the plugin's page ({@code ConfigManager.
	 * setDefaultConfiguration} with override on) writes every declared item's default back, which would put a declared marker back to
	 * false and move the next 55 the player picks. The move itself is pinned in {@code BankPriceMovementWiringTest}, and RuneLite's
	 * real Reset in {@code OpacityResetRuneLiteTest}.
	 */
	@Test
	public void theOpacityMarkerIsARawKeyAndNoConfigItem()
	{
		assertEquals("opacity69Done", BankPriceMovementPlugin.OPACITY_69_DONE_KEY);
		for (Method m : itemMethods())
		{
			assertFalse("the marker is no declared item: " + m.getName(),
				m.getAnnotation(ConfigItem.class).keyName().equals(BankPriceMovementPlugin.OPACITY_69_DONE_KEY));
			assertFalse(m.getName().equals("opacity69Done"));
		}
		assertFalse(BankPriceMovementPlugin.isChangeTextKey("opacity69Done"));
		assertFalse(BankPriceMovementPlugin.isHistoryKey("opacity69Done"));
		assertFalse(BankPriceMovementPlugin.isOptionKey("opacity69Done"));
		assertFalse(BankPriceMovementPlugin.isLegacyKey("opacity69Done"));
	}

	private static Method itemMethod(String keyName)
	{
		for (Method m : itemMethods())
		{
			if (m.getAnnotation(ConfigItem.class).keyName().equals(keyName))
			{
				return m;
			}
		}
		throw new AssertionError("no item " + keyName);
	}

	private static ConfigItem item(String keyName)
	{
		for (Method m : itemMethods())
		{
			final ConfigItem item = m.getAnnotation(ConfigItem.class);
			if (keyName.equals(item.keyName()))
			{
				return item;
			}
		}
		throw new AssertionError("no config item declares the key " + keyName);
	}

	/**
	 * W4: the config panel and the sidebar are the same switch, so they speak the same language - and since
	 * addendum W that language is four column names, which the settings dropdown prints for itself
	 * ({@link SortMode#toString()} is the label). So the description's job is only to name the set, and to teach
	 * the one gesture a settings page cannot show: pressing the lit column again flips the direction.
	 *
	 * <p>This replaces the test that demanded every one of addendum N's six invented sentences ("Biggest
	 * gainers", "Cheapest") appear here. They existed because the pair was undiscoverable in the sidebar; the
	 * arrow of W2 is what made it discoverable, and the sentences went with the {@code SortOrder} enum.
	 */
	@Test
	public void theSortColumnItemNamesTheFourColumnsAndTheFlip()
	{
		final ConfigItem sort = item("sortMode");
		assertEquals("Sort column", sort.name());
		assertEquals("Which column the list is ordered on: Percent change, gp change, Item price or Stack price -"
			+ " pressing the lit column again in the sidebar flips the direction.", sort.description());
		assertEquals(4, sort.position());
		// ...and the four are the four the enum has, so a column added later cannot go unnamed here.
		for (SortMode mode : SortMode.values())
		{
			assertTrue("the settings page never names the sidebar's \"" + mode.label() + "\":\n"
				+ sort.description(), sort.description().contains(mode.label()));
		}
	}

	/**
	 * W4, the direction half: "Biggest first" is the arrow the sort button draws (W2), and the arrow is the only
	 * place the direction is visible in the sidebar - so the description names BOTH ends of the switch and which
	 * way the arrow points at each, rather than leaving a user to tick it and go and look.
	 */
	@Test
	public void theSortDirectionItemNamesBiggestFirstAndTheArrow()
	{
		final ConfigItem descending = item("sortDescending");
		assertEquals("Biggest first", descending.name());
		assertEquals("On is biggest first and the sidebar's arrow points down; off is smallest first and it"
			+ " points up. Items with nothing to sort on always come last.", descending.description());
		assertEquals(5, descending.position());
	}

	/**
	 * O1: the {@code look} item is gone with the One Bar design, and so is its enum. A profile written by the
	 * addendum-N build may still hold the KEY - nothing sweeps it since release 1.2.2, no build the Hub served ever
	 * having stored it - but no item here may ever declare it again, or a stale design name would be read back into
	 * something new.
	 */
	@Test
	public void theLookItemIsGone()
	{
		for (Method m : itemMethods())
		{
			assertFalse("the look config item was deleted by addendum O (O1)",
				LEGACY_LOOK_KEY.equals(m.getAnnotation(ConfigItem.class).keyName()));
		}
	}

	/**
	 * AO1, the same guard for the second key this plugin has deleted for good: {@code holdingOnRows} ("Show stack
	 * value on rows", addendum Q line Q3) chose whether a row printed the per-ITEM reading or the per-STACK one, and
	 * addendum AN's three-line row prints both - line 2 is the stack, line 3 is one item - so the switch reached
	 * nothing drawn and the user, asked whether to keep it, answered "if it doesnt do anything anymore then
	 * remove it".
	 *
	 * <p>A profile written before addendum AO may still hold the KEY - the sweep that removed it, and addendum N's
	 * {@code look} with it, was taken out in release 1.2.2, no build the Hub served ever having stored either - but no
	 * item here may ever declare it again. This file is where a deleted key coming back by a merge is caught: the set assertion above would
	 * fail too, and would be read as "somebody forgot to update the list", which is the wrong reading and the
	 * reason this test says which addendum took it and why.
	 *
	 * <p>Nothing replaces it. The one behaviour it still had is now unconditional: {@link SortMode#GP_MOVE}
	 * compares {@code MovementRow.holdingDeltaGp()} - the whole STACK's move - under every setting, which is
	 * what the switch gave when it was ON rather than the per-item reading it defaulted to. That is a
	 * user-visible change to one column's ordering, and there is no key left to undo it with.
	 */
	@Test
	public void theHoldingSwitchIsGone()
	{
		for (Method m : itemMethods())
		{
			assertFalse("the holdingOnRows config item was deleted by addendum AO (AO1)",
				LEGACY_HOLDING_KEY.equals(m.getAnnotation(ConfigItem.class).keyName()));
		}
		assertFalse("...and no item may declare it under the old name either",
			EXPECTED_KEYS.contains(LEGACY_HOLDING_KEY));
	}
}
