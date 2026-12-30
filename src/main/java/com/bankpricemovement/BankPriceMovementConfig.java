package com.bankpricemovement;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

/**
 * The plugin's single config (contract C39; items 7-9 are addendum O line O2, items 10-11 addendum Q line Q3,
 * item 12 addendum Y line Y1, item 13 1.0.9 part 3, item 14 addendum T line T1, item 15 addendum AU, item 16
 * 1.0.9 part 5, items 17 and 18 1.1.0 part B, items 19 and 20 1.1.0 part C, item 21 1.1.0 part E, item 22 1.1.0
 * part G, items 23 and 24 1.1.0 part J; positions 25 to 27 release 1.2.1's change size and opacity keys, positions 28 to 31 its part 2). Thirty-two items, and every one of them is also a widget in the sidebar: the
 * config panel and the sidebar are the same switch, so a
 * change in either place is written here and read back by the other through {@code ConfigChanged}. The exceptions
 * are the items the settings page does not list at all (see {@code startTab}, the tab used last since 1.1.0,
 * {@code includeLegacyHistory}, and part J's two Slot 1 colours); the two colours added by 1.1.0 part B and the chart
 * colour and its switch added by part C are listed, and are rows of the sidebar's settings menu as well.
 *
 * <p><b>1.2.0 took one away</b>: {@code showHoverText} ("Show hover text", addendum AH, position 14), which chose
 * whether the sidebar's hovers were handed to Swing at all. Every hover left in the sidebar is one short line - the
 * exact bank value, the time of the table, "n of m rows solid", the update line's why, the Refresh tip, "Change
 * sorting", "Clear the search", the icons - so a switch to hide them was one setting more than the plugin needs, and
 * the user (2026-10-08) removed it: the hovers are always on. A stored {@code showHoverText} is swept once at startUp
 * ({@link BankPriceMovementPlugin#unstickShowHoverText()}), and the items below
 * it moved up by one. Twenty-six items became twenty-five.
 *
 * <p><b>1.0.9 part 5 added an eighteenth and hid it</b>: {@code includeLegacyHistory}, whether the Net Worth History
 * tab shows the days recorded before 1.0.9. It was the only item here that RuneLite's settings page did not draw
 * (RuneLite's {@code ConfigItem.hidden}) until 1.1.0 hid {@code startTab} too: the check item in the sidebar's
 * settings menu is its control, and a second one on the page would be a way to turn on a dialog's worth of warning
 * without seeing the warning.
 *
 * <p><b>Addendum AU added a sixteenth, took it away before it shipped, and put a different one in its place</b>:
 * {@code view}, which remembered the last tab used, was deleted on 2026-09-29 ("Yes, always open on Items, no
 * setting"); the same day the user asked for a setting of a different meaning, {@code startTab}, the tab the
 * sidebar opens on, chosen by the player and never changed by the toggle. Nothing stored under the old key is read.
 *
 * <p><b>Addendum AO took one away</b> (AO1), the first key this plugin has ever dropped: {@code holdingOnRows}
 * ("Show stack value on rows", addendum Q line Q3), which chose whether a row printed the per-ITEM reading or the
 * per-STACK one. Addendum AN's three-line row prints BOTH - line 2 is the stack, line 3 is one item - so the
 * switch stopped reaching anything drawn, and the user, asked whether to keep it, answered "if it doesnt do
 * anything anymore then remove it". The one thing it still did was pick {@link SortMode#GP_MOVE}'s comparison
 * key, which is now the STACK's gp move permanently - the reading the switch gave when it was ON, because this is
 * a portfolio tracker and "biggest gainers" over a bank means the holding that gained the most gp. That is a
 * user-visible change to one column's default ordering, and it is recorded as one. A stored {@code holdingOnRows}
 * was swept once at startUp, as addendum N's deleted {@code look} was, until release 1.2.2 took both sweeps out: both
 * items went before the first build the Hub served, so no player's profile holds either key. Sixteen items became
 * fifteen and the two below it moved up by one.
 *
 * <p><b>Addendum AA added a fifteenth</b> (AA1): whether the price fold under the control row - the chip strip
 * over the Min / Max fields - is open. It is a remembered piece of the sidebar's SHAPE rather than a figure or a
 * band, so it takes a road of its own ({@link BankPriceMovementPlugin#isFoldKey}) that reaches the panel and
 * nobody else. It sits directly after {@code bandPresets}, the item it opens the reader's view onto, and the
 * positions below it moved down by one again.
 *
 * <p><b>Addendum Z added the fourteenth</b> (Z1), the one item that is neither a switch nor a number: the three
 * gp bands the fold's chips offer, as one line of shorthand. It sits directly after {@code gpMax} because it is
 * about the same thing those two are - the price band - and the positions below it moved down by one, which they
 * may: positions are not frozen, keys are.
 *
 * <p><b>Addendum Y renamed six of them</b> (Y4) and added the thirteenth (Y1). The names are the gear menu's
 * labels - the menu item IS the config item's {@code name} - so both were re-read in plain words at once:
 * "Show change in gp" and "Show change in %" for the card's two move figures, "Use live prices", "Include coins
 * and platinum tokens", "Include untradeable items" (renamed "Include alch-only untradeables" by addendum AV),
 * "Include inventory and worn items" and "Show stack value on rows". Every stored KEY is untouched by that, and
 * must be: a rename discards the setting. Positions are not frozen and were renumbered to put the new item where
 * the menu lists it.
 *
 * <p><b>Why this interface extends {@link Config} and nothing else.</b> RuneLite's
 * {@code ConfigManager.setDefaultConfiguration} only walks {@code getDeclaredMethods()} of the interface it
 * is given (1.12.37, ConfigManager.java), while {@code ConfigManager.getConfigDescriptor} builds the panel
 * from {@code getMethods()}. An item inherited from a super-interface is therefore rendered but never gets a
 * stored default, and {@code ConfigPanel.createComboBox} then throws an uncaught NPE out of
 * {@code Enum.valueOf(type, null)} - so the whole config panel fails to open. {@code BankPriceMovementConfigTest}
 * guards the flat shape.
 *
 * <p><b>Enums store their {@code name()}.</b> {@code ConfigManager.objectToString} writes
 * {@code ((Enum) object).name()} (ConfigManager.java:1281) and {@code stringToObject} reads it back with
 * {@code Enum.valueOf} (ConfigManager.java:1204-1207), so the stored value is "D1" / "PERCENT_MOVE" whatever
 * {@link MovementWindow#toString()} and {@link SortMode#toString()} answer - those return the LABEL ("1d",
 * "Percent change"), which is what the config panel's combo box shows the user.
 *
 * <p><b>Addendum K renamed the window constants</b> (H1 / H24 / D7 became D1 / D7 / D30 / D90 / D180, because
 * movement is now measured on the daily GUIDE price and an hourly window would read 0 % for every row). A
 * profile written by the first build therefore still holds {@code window=H24}, a string that no longer names a
 * constant; {@link BankPriceMovementPlugin#unstickWindow()} sweeps it at startUp (K9, and the citation there
 * for what RuneLite does with a stored value it cannot unmarshal).
 *
 * <p>Group and key names are frozen from the first release: renaming one discards every user's setting.
 */
@ConfigGroup(BankPriceMovementConfig.GROUP)
public interface BankPriceMovementConfig extends Config {
	/** The config group, shared with {@link BankPriceMovementPlugin}'s {@code ConfigChanged} gate. */
	String GROUP = "bankpricemovement";

	@ConfigItem(
		position = 0,
		keyName = "gpMin",
		name = "Min unit price (gp)",
		description = "Hide items whose unit price is below this. 0 = no lower bound."
	)
	default int gpMin() {
		return 0;
	}

	@ConfigItem(
		position = 1,
		keyName = "gpMax",
		name = "Max unit price (gp)",
		description = "Hide items whose unit price is above this. 0 = no upper bound."
	)
	default int gpMax() {
		return 0;
	}

	/**
	 * Addendum Z line Z1, the fourteenth key and the only one that is not a switch, a number or a choice from a
	 * list: the three quick bands the fold draws under the band button, written the way a player writes a price.
	 * The user asked for them because the three this plugin shipped with are one bank's worth of bands and not
	 * everybody's - "People with large banks might want (1m+, 10m+, 100m+) or other variants" (2026-09-13) - and
	 * the answer is a line here plus three boxes at the foot of the gear menu, which are the same setting - and
	 * which say so by carrying the same words, "Preset price ranges"
	 * ({@link BankPriceMovementPanel#PRESETS_TEXT}, which line Z7 and then addendum AB line AB3 rewrote at the
	 * user's word so that both places name what the boxes DO, in three words;
	 * {@code docs/bank-price-movement-addendum-AB-2026-09-13.md}. The KEY is untouched by either rename, so a
	 * stored trio survives them).
	 *
	 * <p><b>Why a String and not three ints.</b> Three keys would be three settings-page rows, three
	 * {@code ConfigChanged} events per change and an ORDER a user could get wrong in three ways; one line is what
	 * the boxes hold between them, in the shorthand the Min / Max fields already accept
	 * ({@link MovementMath#parseGp(String)}), and it round-trips: {@code BandPresets.format()} writes exactly what
	 * {@code BandPresets.parse} reads back. The value carries the rule as well as the numbers - three DISTINCT
	 * POSITIVE amounts, held smallest first - so a line typed here by hand is sorted rather than obeyed, and a line
	 * that breaks the rule is refused with the stored presets left standing ({@code Prefs.loadPresets} reads
	 * anything unparseable as {@link BandPresets#DEFAULT}, so a hand-edited profile can never leave the fold
	 * without chips).
	 *
	 * <p>It is a PANEL matter and takes a road of its own to prove it ({@link BankPriceMovementPlugin#isPresetKey}):
	 * the service is never told, because a preset decides what the CHIPS offer and not what the list contains -
	 * the band a chip applies is {@code gpMin} / {@code gpMax}, which are two keys above this one and untouched by
	 * a preset change. So editing these never moves a row.
	 */
	@ConfigItem(
		position = 2,
		keyName = "bandPresets",
		name = "Preset price ranges",
		description = "The three quick bands under the band button, in gp shorthand and smallest first -"
			+ " for example 1m, 10m, 100m."
	)
	default String bandPresets() {
		// The literal rather than BandPresets.DEFAULT.format(), for the reason every default on this interface is
		// a constant: ConfigManager stores what this body answers, and a stored default that could change with a
		// formatter is a stored default that could stop matching what the boxes print.
		// BankPriceMovementConfigTest pins the two together.
		return "100k, 1m, 10m";
	}

	/**
	 * Addendum AA line AA1, the fifteenth key: whether the price fold - the chip strip the item above fills, over
	 * the Min / Max fields - is drawn under the control row. The user asked for it on the addendum Z build, with a
	 * picture of the open fold: "can you by default have 'All items' expanded too so the user can see the quick
	 * price presets on the main tab? ... currently it starts minimized" (2026-09-13).
	 *
	 * <p><b>So the default is true</b>, which is the whole of the request: the three quick bands were made editable
	 * one wave ago and a control nothing shows is a control nobody edits. A reader who prefers the short header
	 * closes the fold once with the band button and the choice is remembered - which is the other half, and the
	 * reason this is a stored key rather than a constant.
	 *
	 * <p><b>Its name follows the item above it</b> (addendum AB line AB3,
	 * {@code docs/bank-price-movement-addendum-AB-2026-09-13.md}): the user renamed those three boxes "Preset price
	 * ranges", so what SHOWS them is "Show preset price ranges" and the description names them the same way. Two
	 * settings-page rows that uncover one another should not be two different nouns; the key is untouched.
	 *
	 * <p>It sits directly after {@code bandPresets} because it decides whether that item is visible at all, and it
	 * takes a road of its own ({@link BankPriceMovementPlugin#isFoldKey}) that reaches the panel and stops there.
	 * Not the filter's: the fold is where the band is TYPED, never a bound itself, so opening or closing it moves
	 * no row - {@code gpMin} and {@code gpMax} keep whatever the user last applied, and a closed fold still filters.
	 * Not the option road either: no figure is recomputed, so the service is never told.
	 */
	@ConfigItem(
		position = 3,
		keyName = "foldOpen",
		name = "Show preset price ranges",
		description = "Keep the preset price ranges and the Min / Max fields open under the sort button."
			+ " Clicking the band button folds them away or back."
	)
	default boolean foldOpen() {
		return true;
	}

	/**
	 * The column half of the sidebar's ordering, and since addendum W the dropdown here lists exactly the four
	 * columns the sidebar's own sort menu lists, in the same order and the same words (W1): "Percent change",
	 * "gp change", "Item price", "Stack price". {@link SortMode#toString()} is the label, so the settings page
	 * needs no vocabulary of its own.
	 *
	 * <p>These two items are a PAIR, and addendum W is what made the pair readable: the sort button now draws
	 * the lit column with an ARROW for the direction, so "Sort column" plus "Biggest first" is literally what a
	 * user sees over there - where addendum N had to invent six sentences ("Biggest gainers", "Cheapest") to
	 * give the same pair a name, and this description had to teach them. What a settings page still cannot show
	 * is the gesture, so the description says it: pressing the lit column again flips the direction.
	 *
	 * <p>The two stored KEYS are frozen (a rename discards every user's setting) and so is every constant name
	 * behind this one - adding a column is allowed, renaming one is not.
	 */
	@ConfigItem(
		position = 4,
		keyName = "sortMode",
		name = "Sort column",
		description = "Which column the list is ordered on: Percent change, gp change, Item price or Stack price -"
			+ " pressing the lit column again in the sidebar flips the direction."
	)
	default SortMode sortMode() {
		return SortMode.PERCENT_MOVE;
	}

	/**
	 * The direction half of the pair, and since addendum W it is a thing a user can SEE: it is the arrow the
	 * sidebar's sort button draws beside the lit column (W2), down for biggest first and up for smallest. The
	 * description names both ends, because half the ordering is invisible from this page otherwise.
	 */
	@ConfigItem(
		position = 5,
		keyName = "sortDescending",
		name = "Biggest first",
		description = "On is biggest first and the sidebar's arrow points down; off is smallest first and it"
			+ " points up. Items with nothing to sort on always come last."
	)
	default boolean sortDescending() {
		return true;
	}

	@ConfigItem(
		position = 6,
		keyName = "window",
		name = "Movement window",
		description = "How far back the guide-price change is measured: 1d, 7d, 30d, 90d or 180d."
	)
	default MovementWindow window() {
		return MovementWindow.DEFAULT;
	}

	/**
	 * Addendum O line O2, the first of three: whether the hero card prints the whole-bank total. The user asked
	 * for the card's three figures to be independently hideable - "have an option to show/hide the bank value
	 * and pnl and percentage" (2026-09-09) - and these three items are that option, carried between the config
	 * panel, the card's right-click menu and the panel by {@link HeroVisibility}.
	 *
	 * <p>Presentation only, so like addendum N's deleted {@code look} item it is NOT part of {@link RowFilter}:
	 * the panel's {@code applyHeroVisibility} re-renders the card and nothing else moves, and no figure this
	 * hides stops being computed - {@code state.portfolio} still echoes the whole bank on the dev bridge.
	 */
	@ConfigItem(
		position = 7,
		keyName = "showBankValue",
		name = "Show bank value",
		description = "Show the whole-bank total on the card"
	)
	default boolean showBankValue() {
		return true;
	}

	/** O2, the second: the gp half of the card's move line ("+12.4m"). Renamed by Y4. */
	@ConfigItem(
		position = 8,
		keyName = "showBankMoveGp",
		name = "Show change in gp",
		description = "Show the bank's gp change for the chosen window"
	)
	default boolean showBankMoveGp() {
		return true;
	}

	/**
	 * O2, the third: the percentage half of the card's move line ("+1.0%"). With the gp half off as well the
	 * move line is removed altogether, and the direction triangle with it (O3). Renamed by Y4.
	 */
	@ConfigItem(
		position = 9,
		keyName = "showBankMovePct",
		name = "Show change in %",
		description = "Show the bank's percentage change for the chosen window"
	)
	default boolean showBankMovePct() {
		return true;
	}

	/**
	 * Addendum Q line Q3, the first of the two it still has - the third, {@code holdingOnRows}, is gone with
	 * addendum AO line AO1: whether coins and the 1,000 gp a platinum token is worth count in
	 * the bank value. They always have (addendum P), and the user asked for the choice - "i would like options
	 * for 1) include coins and platinum tokens in total" (2026-09-11) - so the item defaults to ON and is a way
	 * to take the cash back OUT of the headline for a reader who thinks of their bank as the stacks alone.
	 *
	 * <p>Nothing is lost by turning it off: {@code BankSnapshot.currencyGp} still records what was counted, so
	 * the switch needs no bank visit in either direction (Q4). It is not a {@link RowFilter} field - cash is
	 * never a ROW - but unlike addendum O's three it is not presentation either: {@code PriceService} passes 0
	 * into {@code PortfolioMath} while it is off, so the bank value and every window's two sides are recomputed.
	 * It travels with the gear menu's other switches as one {@link ViewOptions}.
	 */
	@ConfigItem(
		position = 10,
		keyName = "countCash",
		name = "Include coins and platinum tokens",
		description = "Coins and platinum tokens (1,000 gp each) count in the bank value"
	)
	default boolean countCash() {
		return true;
	}

	/**
	 * Q3, the second: whether stacks the Grand Exchange will not trade are listed at their High Alchemy value
	 * ("i would like options for ... 2) include untradables"). Default OFF, because the list this plugin is for
	 * is the tradeable one and an untradeable stack has no guide price and therefore no movement at all: it
	 * arrives as a row with an "alch" tag where the move figures go, counted in the bank value and in the
	 * "N of M stacks" line, and in no window's sums (Q5).
	 *
	 * <p>Since addendum AV ({@code docs/bank-price-movement-addendum-AV-2026-09-28.md}) it reaches the ALCH-ONLY
	 * untradeables alone: one RuneLite maps onto tradeable parts - a charged bow, crystal armour, a slayer helmet -
	 * is always listed and counted at those parts' prices, as RuneLite's own bank value counts it. Only the name and
	 * the description changed (the user's words); the key, its type, its default and its position did not.
	 */
	@ConfigItem(
		position = 11,
		keyName = "countUntradeables",
		name = "Include alch-only untradeables",
		description = "Counts untradeables with no tradeable parts, at alch value."
	)
	default boolean countUntradeables() {
		return false;
	}

	/**
	 * Addendum Y line Y1, the thirteenth item and the fifth field of {@link ViewOptions}: whether what the player
	 * is CARRYING - the inventory and the worn gear - is counted and listed beside the bank's own stacks. The user
	 * asked for it in those words - "i would also like to add an option that is on by default (Include inventory
	 * and gear equipped) that makes sure to include all items in our inventory and worn items gear equipped tab"
	 * (2026-09-13) - and it defaults ON, because a "bank value" that ignores the 100m of gear a player is standing
	 * in is not the figure they mean.
	 *
	 * <p><b>The description says WHEN, because the answer is not "always"</b> (Y2). The two containers are read at
	 * exactly two moments, both of them already client-thread work this plugin does: the bank container event it
	 * has always handled, and the Refresh link. An inventory change between the two is not tracked - deliberately,
	 * the user's own choice - so a row's quantity follows the next bank visit or the next Refresh and nothing else.
	 *
	 * <p><b>Addendum AS moved a visit's read to the CLOSE, so the sentence names the close.</b> With the bank open, a
	 * bank event that finds the bank, the inventory or the worn gear changed since the last read is held and read
	 * once - when the bank closes (a logout or a hop counts as a close), or when the Refresh link is clicked with it
	 * still open - so "when you open the bank" had become the moment a change is noticed, not the one it is read.
	 * The one sentence leaves out reads that come EARLIER than it promises: a changed bank event is still read at
	 * once when there is no earlier read of that account and profile since the plugin started to compare it with
	 * (the first bank of a client run, or another account's first), or when the bank is not known to be open. And
	 * it leaves out one gap: a close with nothing held reads nothing, so a gear swap made inside a visit that changed
	 * nothing else waits for Refresh or the next visit - Y2's gap between two moments, not a new one.
	 *
	 * <p>An item held in two places is ONE row with the quantities summed, and its tooltip names the split
	 * ("3 in bank, 1 in inventory, 1 worn"); the card's hover says the total includes them (Y3). Off, every figure
	 * is the bank alone - byte for byte the addendum X sidebar.
	 */
	@ConfigItem(
		position = 12,
		keyName = "countInventory",
		name = "Include inventory and worn items",
		description = "Items in your inventory and worn items count in the bank value and are listed with the bank's"
			+ " stacks. They are read when you close the bank or press Refresh."
	)
	default boolean countInventory() {
		return true;
	}

	/**
	 * 1.0.9 part 3, the seventeenth item and the sixth field of {@link ViewOptions}: whether what the player has in
	 * the Grand Exchange's eight offers is counted and listed beside the bank's own stacks. The user banked, logged
	 * out with about 50m sitting in offers, and the day's reading was 50m short: what is in an offer belongs to the
	 * player and was counted nowhere. Default ON, for the same reason {@code countInventory} is.
	 *
	 * <p><b>What is counted.</b> In a sell offer, the items not yet sold (still the player's) and the coins received
	 * so far and not yet collected; in a buy offer, the items bought and not yet collected and the coins still
	 * committed to the part not yet filled, including the change a lower fill hands back. An item held in an offer
	 * and in the bank is ONE row with the quantities added, and its detail names the split ("3 in bank, 2 in the
	 * Grand Exchange"). The items count at the item's price like any other stack; the coins count in the bank value
	 * under the coins switch ({@code countCash}), as the carried coins do. Off, every figure is exactly what it was
	 * without this item.
	 *
	 * <p><b>The known limit, said in the description.</b> The eight offers are read at exactly the moments the
	 * inventory and the worn gear are read - a bank event, the bank's close, Refresh - and never when an offer
	 * changes, because reading on every offer event would put a read and a redraw on every fill. An offer that fills
	 * or is placed with the bank closed therefore shows at the next read moment, not at once. Moving items from the
	 * inventory into an offer between two reads leaves the reading as it was, which is the right figure (the items
	 * were counted as carried); the case this item exists for is the read taken while offers are open.
	 */
	@ConfigItem(
		position = 13,
		keyName = "countGrandExchange",
		name = "Include Grand Exchange offers",
		description = "Items in your Grand Exchange offers, and the coins committed to them or waiting to be"
			+ " collected, count in the bank value and are listed with the bank's stacks. They are read when you"
			+ " close the bank or press Refresh."
	)
	default boolean countGrandExchange() {
		return true;
	}

	/**
	 * Addendum T line T1, the last item on the settings page: whether an item the Grand Exchange is actually TRADING is
	 * priced from the wiki's live traded series rather than from Jagex's guide table. The user asked
	 * for it in those words - "for the current 24 hour window if its accurate we should use live prices so people
	 * can refresh and see live changes" (2026-09-12) - and the answer is a switch rather than a rewrite because a
	 * live price is only better where there is trade behind it: on this bank today the live 1d figure and the guide
	 * 1d figure differ by a median 4.3 points a row, and 87 rows read over 20 % under live against 1 under guide,
	 * almost all of them junk nobody buys ({@code docs/research/live-1d-study-2026-09-12.md}).
	 *
	 * <p>So the switch is not "live prices" wholesale. Since contract 1.2.0 (which retired T3's three liquidity checks
	 * and addendum V's two more) a stack with any trade in the last 24 hours or yesterday is priced from the last 24 hours of trades -
	 * yesterday's average moved by the same-side move since - and the figure carries a GRADE: a soft one says why in a word under the
	 * percentage ("low vol 3", "spread 55%", "last 1d ago"). Only a stack with no trades at all
	 * keeps the guide price it has always had. With the switch OFF not one traded request is made and every figure is
	 * exactly what addenda K to S produced - which is also the only setting in which the plugin's figures match the
	 * Grand Exchange website to the gp.
	 *
	 * <p>Default ON (the user's choice). It travels with the gear menu's other four as one {@link ViewOptions},
	 * takes the same {@code ConfigChanged} road as they do ({@link BankPriceMovementPlugin#isOptionKey(String)}),
	 * and is the first check item in the gear's last group.
	 */
	@ConfigItem(
		position = 15,
		keyName = "livePrices",
		name = "Use live prices",
		description = "Actively traded items are priced from the last 24 hours of trades; a word under the percentage says"
			+ " why a figure is uncertain. Items with no trades keep the guide price"
	)
	default boolean livePrices() {
		return true;
	}

	/**
	 * Addendum AU, the sixteenth item: which tab the sidebar shows when the plugin starts - Items, the list, or Net
	 * Worth History, the chart. The user, 2026-09-29: "in settings i want the default load tab option, by default have
	 * the plugin load into the items tab but have the option there for them to change that to open onto the net worth
	 * history tab".
	 *
	 * <p><b>Since 1.1.0 part A it is the tab used LAST and no longer a choice</b> (the user, 2026-10-03: one tidied
	 * settings menu, and the sidebar opening on the tab it showed last): the Items | Net Worth History toggle's press
	 * writes it, the menu's start-tab group is gone, and the item is HIDDEN from the settings page - the stored key is
	 * unchanged, so a player's chosen start tab simply becomes their last tab, and no migration is needed. It is a
	 * piece of the sidebar's SHAPE, like {@code foldOpen}, so it takes a road of its own
	 * ({@link BankPriceMovementPlugin#isStartTabKey}) that reaches the panel and nobody else: it does not switch the
	 * tab that is showing now, and the service is never told.
	 */
	@ConfigItem(
		position = 16,
		keyName = "startTab",
		name = "Last tab",
		description = "The tab the sidebar showed last. It opens there next time.",
		hidden = true
	)
	default SidebarView startTab() {
		return SidebarView.ITEMS;
	}

	/**
	 * 1.0.9 part 5, the eighteenth item and the last: whether the Net Worth History tab shows the days recorded
	 * before 1.0.9. Those readings did not count the Grand Exchange offers, so for a player who keeps much of their
	 * bank on offer they read low; the tab hides them unless the reader asks for them, and nothing is deleted.
	 *
	 * <p>HIDDEN from the settings page: the sidebar menu's check item is the control, and turning it on asks
	 * a question the settings page has no room for. It is stored all the same, so the answer survives a restart.
	 * It is a piece of the sidebar's SHAPE, like {@code foldOpen}, so it takes a road of its own
	 * ({@link BankPriceMovementPlugin#isLegacyKey}) that reaches the panel and nobody else: the service is never
	 * told, because what is drawn changes and no figure does.
	 */
	@ConfigItem(
		position = 17,
		keyName = "includeLegacyHistory",
		name = "Include days before v1.0.9",
		description = "Show net worth readings recorded before v1.0.9 on the Net Worth History tab."
			+ " They did not count Grand Exchange offers.",
		hidden = true
	)
	default boolean includeLegacyHistory() {
		return false;
	}

	/**
	 * 1.1.0 part B, the nineteenth item: the colour of a RISE on both tabs - the card's figures, triangle and edge, every
	 * Items row's rail and figures, the Net Worth History card, its day list and its chart. Default the client's own green
	 * ({@code ColorScheme.PROGRESS_COMPLETE_COLOR}), which is also what the sidebar drew before the item existed, so a
	 * reader who never touches it sees nothing change.
	 *
	 * <p>VISIBLE on the settings page, unlike the three hidden items above it, because a colour needs no question asked
	 * before it is changed: the page's own picker is as good as the sidebar's. It is also a row of the sidebar's settings
	 * menu, whose picker redraws both tabs as it is moved. A stored colour equal to the default is read as "no colour
	 * chosen" ({@code Widgets.setMoveColours}), so the two spellings of the default draw the same pixels. It takes a
	 * road of its own ({@link BankPriceMovementPlugin#isColourKey}) of the fold's shape: the panel is told and the service
	 * never is - what is drawn changes and no figure does.
	 */
	@ConfigItem(
		position = 18,
		keyName = "upColour",
		name = "Up colour",
		description = "The colour of a rise, on both tabs."
	)
	default Color upColour() {
		return Widgets.MOVE_UP_DEFAULT;
	}

	/**
	 * 1.1.0 part B, the twentieth item: the colour of a FALL on both tabs, as {@link #upColour} is of a rise. Default the
	 * lifted red the sidebar prints a falling figure in ({@code Widgets.MOVE_DOWN_TEXT}, 5.05:1 on the card where the
	 * client's own red is 3.63:1), which is why a stored colour equal to it reads as "no colour chosen": the built-in
	 * mark and edge keep the deeper red they have always had.
	 */
	@ConfigItem(
		position = 19,
		keyName = "downColour",
		name = "Down colour",
		description = "The colour of a fall, on both tabs."
	)
	default Color downColour() {
		return Widgets.MOVE_DOWN_TEXT;
	}

	/**
	 * 1.1.0 part C, the twenty-first item: whether the Net Worth History chart is drawn in ONE colour - {@link #chartColour}
	 * - instead of following its range in the up and down colours. Default ON since part D (the user's look, 2026-10-04:
	 * "by default lets put 'single chart color' toggled on and have it as the 2h gold color"), so a player who never
	 * touched it sees the chart in the gold; off, the chart follows its range as it did before the setting existed. A
	 * check item of the sidebar's settings menu as well, under its "Net worth chart" caption, where ticking it also brings
	 * the Net Worth History tab into view so the change is seen at once (the user, 2026-10-03).
	 *
	 * <p>VISIBLE on the settings page, like the two colours of part B, and on a road of their own
	 * ({@link BankPriceMovementPlugin#isChartKey}): the panel is told and the service never is - what is drawn changes and
	 * no figure does.
	 */
	@ConfigItem(
		position = 20,
		keyName = "singleChartColour",
		name = "Single chart colour",
		description = "Draw the net worth chart in one colour instead of the up and down colours."
	)
	default boolean singleChartColour() {
		return true;
	}

	/**
	 * 1.1.0 part C, the twenty-second item: the one colour the Net Worth History chart's line, fill and latest point are
	 * drawn in while {@link #singleChartColour} is on. Default the logo gold, the face of the 2h coin
	 * ({@code Widgets.CHART_COLOUR_DEFAULT}). It is the swatch at the end of the menu's "Single chart colour" row, which
	 * opens RuneLite's colour picker, and it is read on the same road as the switch above.
	 */
	@ConfigItem(
		position = 21,
		keyName = "chartColour",
		name = "Chart colour",
		description = "The net worth chart's colour while Single chart colour is on."
	)
	default Color chartColour() {
		return Widgets.CHART_COLOUR_DEFAULT;
	}

	/**
	 * 1.1.0 part E, the twenty-third item: whether the sidebar HIDES every gp amount and every item quantity - the user's
	 * streamer view (2026-10-04): an eye beside the Discord icon on the hero card turns it on and off. Default OFF, so the
	 * sidebar is exactly what it was for a player who never presses the eye.
	 *
	 * <p>What hides is every number that says how much the player has or how much it is worth - the card's total and gp
	 * move, each Items row's stack value, gp change and "n x price" line and the stack number in its picture, the open
	 * row's amounts, the History readout, the day rows' totals and gp changes, the chart's high and low - each as a FIXED
	 * mask that never depends on the number. What stays is names, pictures, every percentage, dates, the chart's shape,
	 * the price band and the counts of rows ({@link AmountMask}).
	 *
	 * <p>VISIBLE on the settings page, like the colours, and on a road of its own
	 * ({@link BankPriceMovementPlugin#isHideKey}) of the fold's shape: the panel is told and the service never is - what is
	 * drawn changes and no figure does. The eye's own press comes back that way only when it was not the sidebar's write.
	 */
	@ConfigItem(
		position = 22,
		keyName = "hideAmounts",
		name = "Hide amounts",
		description = "Hide every gp amount and item quantity in the sidebar, keeping item names and percentages."
			+ " For streaming."
	)
	default boolean hideAmounts() {
		return false;
	}

	/**
	 * 1.1.0 part G, the twenty-fourth item: whether the Items list shows its ALCH rows - the untradeables with no tradeable
	 * parts, at their High Alchemy value - which never move and, for a bank full of them, bloat the list. Default OFF: the
	 * list is the items that have a price movement. The user, 2026-10-04: "people will want to see their alch only items in
	 * the item cells sometimes, perhaps they want to alch one" - so the sidebar's List options menu (the two gears at the
	 * end of the search box) carries the tick, and a search finds an alch item whatever the tick says.
	 *
	 * <p>It decides what is LISTED and nothing else: the bank value and the Net Worth History tab are still decided by
	 * "Include alch-only untradeables" ({@code countUntradeables}) alone. VISIBLE on the settings page, and on a road of its
	 * own ({@link BankPriceMovementPlugin#isAlchKey}) of the fold's shape: the panel is told and the service never is - which
	 * rows are drawn changes and no figure does.
	 */
	@ConfigItem(
		position = 23,
		keyName = "showAlchRows",
		name = "Show alch-only items",
		description = "Lists untradeables with no tradeable parts, at alch value. Searching finds them either way."
	)
	default boolean showAlchRows() {
		return false;
	}

	/**
	 * 1.1.0 part J, the twenty-fifth item: the colour of a RISE saved in the colour presets' "Slot 1" - the first half of the
	 * one preset the reader writes themselves (the user, 2026-10-04: a slot for one up and one down colour "they can load
	 * again at any point"). Default Classic's rise, the built-in green, so Slot 1 starts as Classic.
	 *
	 * <p>HIDDEN from the settings page, like {@code includeLegacyHistory} and {@code startTab}: the sidebar's "Save current
	 * colours to Slot 1" row writes it and nothing else is a control for it. It takes a road of its own
	 * ({@link BankPriceMovementPlugin#isSlotKey}) of the colours' shape: the panel is told and the service never is.
	 */
	@ConfigItem(
		position = 24,
		keyName = "slotUpColour",
		name = "Slot 1 up colour",
		description = "The colour of a rise saved in the colour presets' Slot 1.",
		hidden = true
	)
	default Color slotUpColour() {
		return Widgets.MOVE_UP_DEFAULT;
	}

	/**
	 * 1.1.0 part J, the twenty-sixth item: the colour of a FALL saved in Slot 1, {@link #slotUpColour}'s twin. Default
	 * Classic's fall, the lifted red ({@code Widgets.MOVE_DOWN_TEXT}). Hidden for the same reason.
	 */
	@ConfigItem(
		position = 25,
		keyName = "slotDownColour",
		name = "Slot 1 down colour",
		description = "The colour of a fall saved in the colour presets' Slot 1.",
		hidden = true
	)
	default Color slotDownColour() {
		return Widgets.MOVE_DOWN_TEXT;
	}

	/**
	 * Release 1.2.1, the first of three change settings: how big the gp change is drawn on an Items row - Small, Normal (what every release
	 * drew before), Large or Largest ({@link ChangeSize}). A bar of the sidebar's List options menu (the two gears beside the
	 * search box) is the control (a player asked for it, 2026-10-20: the gp change was hard to read).
	 *
	 * <p>HIDDEN from the settings page, like {@code slotUpColour}: the menu is the one place the three change settings live, so
	 * RuneLite's page does not list them. It takes a road of its own ({@link BankPriceMovementPlugin#isChangeTextKey}) of the
	 * colours' shape - the panel is told and the service never is, because what is drawn changes and no figure does.
	 */
	@ConfigItem(
		position = 26,
		keyName = "gpChangeSize",
		name = "GP change size",
		description = "How big the gp change is on each Items row.",
		hidden = true
	)
	default ChangeSize gpChangeSize() {
		return ChangeSize.NORMAL;
	}

	/** Release 1.2.1, the second: {@link #gpChangeSize}'s twin for the percentage change. Hidden for the same reason. */
	@ConfigItem(
		position = 27,
		keyName = "pctChangeSize",
		name = "Percent change size",
		description = "How big the percent change is on each Items row.",
		hidden = true
	)
	default ChangeSize pctChangeSize() {
		return ChangeSize.NORMAL;
	}

	/**
	 * Release 1.2.1, the third: how solid the gp change is, as a percentage of the way from the card's own grey to
	 * the percentage's colour - 100 is the percentage's colour exactly, and the default, 69 (55 in release 1.2.1, 45 before it), is
	 * a little brighter than the 45 every earlier release drew it at. Whole numbers 20 to 100 ({@link ChangeText}); a stored value
	 * outside that reads as 69. Hidden for the reason {@link #gpChangeSize} is, and on the same road. It is called "Opacity"
	 * wherever the player reads it (part 2); the key keeps its first spelling. A 1.2.1 profile holds 55 here (RuneLite writes a
	 * missing default into the profile), so start-up moves a stored 55 to 69 once ({@link BankPriceMovementPlugin#switchOpacityTo69}).
	 */
	@ConfigItem(
		position = 28,
		keyName = "gpBrightness",
		name = "GP change opacity",
		description = "How solid the gp change is, from 20 to 100. 100 is the same colour as the percent change.",
		hidden = true
	)
	default int gpBrightness() {
		return ChangeText.DEFAULT_BRIGHTNESS;
	}

	/**
	 * Release 1.2.1 part 2, position 28: {@link #gpChangeSize}'s twin for the Net Worth History tab's day rows - Small,
	 * Normal (what the tab always drew), Large or Largest, a gp figure of 8, 10, 12 or 13 px. The tab's options menu holds the bar;
	 * the key is hidden for the reason the Items one is and takes the same road ({@link BankPriceMovementPlugin#isHistoryKey}). The
	 * History tab's three are INDEPENDENT of the Items tab's: a size chosen on one tab never moves the other.
	 */
	@ConfigItem(
		position = 29,
		keyName = "historyGpChangeSize",
		name = "History GP change size",
		description = "How big the gp change is on each Net Worth History day.",
		hidden = true
	)
	default ChangeSize historyGpChangeSize() {
		return ChangeSize.NORMAL;
	}

	/** Release 1.2.1 part 2, position 29: the History day rows' percentage, 11, 14, 16 or 17 px bold ({@link ChangeSize#historyPctPx}). */
	@ConfigItem(
		position = 30,
		keyName = "historyPctChangeSize",
		name = "History percent change size",
		description = "How big the percent change is on each Net Worth History day.",
		hidden = true
	)
	default ChangeSize historyPctChangeSize() {
		return ChangeSize.NORMAL;
	}

	/**
	 * Release 1.2.1 part 2, position 30: {@link #gpBrightness}'s twin for the History tab, 20 to 100, and the default is 69 here
	 * as there - the tab's gp figures were drawn at 45 until release 1.2.1, and the key shipped there with 55, so a 1.2.1 profile
	 * holds 55 here too and start-up moves it with the Items one ({@link BankPriceMovementPlugin#switchOpacityTo69}).
	 */
	@ConfigItem(
		position = 31,
		keyName = "historyGpOpacity",
		name = "History GP change opacity",
		description = "How solid the gp change is on the Net Worth History tab, from 20 to 100.",
		hidden = true
	)
	default int historyGpOpacity() {
		return ChangeText.DEFAULT_BRIGHTNESS;
	}

	/**
	 * Release 1.2.1 part 2, position 31: the range the Net Worth History chart was left on - "7d", "30d", "90d" or "all"
	 * ({@link BankHistoryRange#label}). Empty is "nothing stored": the card's window picks the range, as it did before, and the first
	 * change of the range (the chart's own bar, the card's window chip or the bridge) stores the new one. A String and not the enum
	 * because an enum item cannot say "nothing stored" - RuneLite writes the interface's default over a fresh profile - and a
	 * stored word that is not one of the four reads as nothing. Hidden: the chart's bar is the control.
	 */
	@ConfigItem(
		position = 32,
		keyName = "historyRange",
		name = "History chart range",
		description = "The range the Net Worth History chart was left on: 7d, 30d, 90d or all.",
		hidden = true
	)
	default String historyRange() {
		return "";
	}

	/**
	 * Release 1.2.4, position 14 (directly after the Grand Exchange switch, the later items one place down): whether bonds count - the tradeable Old School Bond and the untradeable one, in the
	 * bank, the inventory, the Grand Exchange offers and the bond pouch. The switch sits ON TOP of the place switches:
	 * a bond in the inventory also needs "Include inventory and worn items", one in an offer also needs "Include Grand
	 * Exchange offers"; the bank and the pouch need only this one. An untradeable bond is valued at 90% of a tradeable one.
	 */
	@ConfigItem(
		position = 14,
		keyName = "countBonds",
		name = "Include bonds",
		description = "Bonds count in the bank value and are listed with the bank's stacks, including the bond pouch."
			+ " An untradeable bond counts at 90% of a tradeable one."
	)
	default boolean countBonds() {
		return true;
	}

	/** Release 1.4.0, the last item: the sidebar button's picture. The settings menu has the same six choices. */
	@ConfigItem(
		position = 33,
		keyName = "sidebarIcon",
		name = "Sidebar icon",
		description = "The picture on the sidebar button."
	)
	default SidebarIcon sidebarIcon() {
		return SidebarIcon.DEFAULT;
	}
}
