package com.bankpricemovement;

import com.google.gson.Gson;
import com.google.inject.Provides;
import java.awt.Color;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Named;
import javax.swing.SwingUtilities;
import java.util.TreeMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GrandExchangeOfferChanged;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.RuneLiteProperties;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneScapeProfileType;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.ClientUI;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import okhttp3.OkHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 2h Bank Portfolio Tracker: every tradeable stack in your bank, with what it is worth now and what its guide price
 * has done over the last day, week, month, quarter or half year, filtered by a gp band and sorted three ways.
 *
 * <p>Wiring (see {@code docs/bank-price-movement-design-2026-09-08.md}, addendum K, and
 * {@code docs/bank-price-movement-addendum-L-2026-09-08.md}): the bank is read on the CLIENT thread from
 * {@code ItemContainerChanged} ({@link BankReader}) and persisted per account; "now" is the Jagex GUIDE price
 * out of RuneLite's own item table (K1) and "then" is the same table as the OSRS wiki published it on an
 * earlier calendar DAY, fetched through {@link GuidePriceClient} on OkHttp's own threads ({@code enqueue},
 * never {@code execute}); {@link PriceService} schedules the fetches on RuneLite's shared
 * {@link ScheduledExecutorService}, does the maths there and publishes finished rows to
 * {@link BankPriceMovementPanel} through {@code SwingUtilities.invokeLater}. Nothing in this plugin blocks
 * the client thread or the EDT.
 *
 * <p>Addendum L costs a few small requests a day (L10): {@code fetchRevisionIndex} for the guide page's history,
 * cached as {@code revindex.json} and refetched at six hours old or when RuneLite is ahead of it (contract 1.1.2), and
 * one batched {@code fetchTables} for every revision body still missing. Both are the service's calls; this class only
 * hands it the client and the store they go through.
 *
 * <p>Addendum T adds a second feed behind a switch ({@code livePrices}, T1): {@link TradedPriceClient} over the
 * wiki's {@code /latest} and {@code /24h} traded endpoints, built here from the same two injected collaborators
 * and handed to {@link PriceService} at construction (seam S2). It is asked for nothing while the switch is off,
 * so that setting is the guide-only plugin of addenda K to S down to the last request.
 *
 * <p>Addendum AS ({@code docs/handoff/plan-AS-bank-hold-2026-09-21.md}) puts a HOLD in front of
 * {@link PriceService#setBank}: every deposit and withdrawal posts a bank {@code ItemContainerChanged}, and reading
 * each one priced the whole bank and redrew the sidebar in the middle of a player's gear swap. So an event whose
 * three containers - the bank's slots, and the inventory and the worn gear as the client holds them at that moment -
 * add up to the last read's ({@link #fingerprint(Item[], Item[], Item[])}) costs nothing; a changed one is read at
 * once only while the bank is not known to be open, or when there is no last read of this account to hold it
 * against (the first bank of a run, or another account's first); and otherwise, while the bank is open
 * ({@code WidgetLoaded} / {@code WidgetClosed} on {@link InterfaceID#BANKMAIN}), the change is held and read ONCE -
 * when the bank closes, when the Refresh link is clicked with it open, or when the session ends. A change still held
 * when the client itself exits is not read at all (see {@link #onClientShutdown}). The panel is told the hold's
 * state through {@code BankPriceMovementPanel.setBankHold} and lights the Refresh link's glow from it; the service,
 * the stored bank and the account guards are untouched.
 *
 * <p>Plugin Hub rule: no client is built here and no Gson is built here - both are injected, because the Hub
 * forbids a plugin making its own (it would escape RuneLite's interceptors and its shared connection pool).
 */
@PluginDescriptor(
	name = "2h Bank Portfolio Tracker",
	description = "Your bank's value and price movement over 1 to 180 days: live prices, your inventory and worn items, gp filters, and sorting by percent, gp, item or stack price"
		// The version, appended as a constant expression (an annotation takes nothing else): the Hub page and the
		// client's plugin list then say which build a player is reading about. Version.CURRENT is bumped by hand.
		+ " (v" + Version.CURRENT + ")",
	tags = {"bank", "price", "prices", "ge", "grand exchange", "guide price", "portfolio", "wiki", "flipping", "money", "bonds"},
	// The Plugin Hub slug, which is what Plugin.getPluginDirectory() names the data directory after and what it
	// refuses to run without (addendum AD). PriceStore.DIR_NAME is the one spelling of it.
	internalName = PriceStore.DIR_NAME,
	// ...and the folder that directory is MOVED from, once, the first time it is asked for: every build up to
	// addendum AC wrote ~/.runelite/bank-portfolio-tracker/, and a user who installs an updated plugin must keep
	// their remembered bank, their baselines and their traded buckets rather than start over.
	legacyDataDirectory = PriceStore.DIR_NAME
)
public class BankPriceMovementPlugin extends Plugin {
	/** Where the nav button sits in the sidebar; the same band the bundled information panels use. */
	static final int NAV_PRIORITY = 6;
	/**
	 * The three stored keys of addendum O's show/hide switches, as {@link BankPriceMovementConfig} declares
	 * them (O2). Named here because three things use them: the {@code ConfigChanged} route that re-renders the
	 * card, the pref seam the card's right-click checkboxes write through, and
	 * {@link #isHeroKey(String)}.
	 */
	static final String SHOW_VALUE_KEY = "showBankValue";
	static final String SHOW_GP_KEY = "showBankMoveGp";
	static final String SHOW_PCT_KEY = "showBankMovePct";
	/**
	 * The two stored keys addendum Q's gear menu still has (Q3), which travel with the three below as one
	 * {@link ViewOptions}. The menu opened with a third, {@code holdingOnRows}, which addendum AO deleted once
	 * addendum AN's three-line row printed the stack AND the item and left it nothing to choose. They are named
	 * here for the same three users as the hero keys above - the {@code ConfigChanged} route, the pref seam the gear's check items write through and
	 * {@link #isOptionKey(String)} - but they take a DIFFERENT road from there: both change what the figures are,
	 * not merely whether they are painted, so the service is told as well as the panel.
	 */
	static final String COUNT_CASH_KEY = "countCash";
	static final String COUNT_UNTRADEABLES_KEY = "countUntradeables";
	/**
	 * Addendum T's live-price switch (T1), which landed as the fourth key of the same {@link ViewOptions} and is
	 * the third since addendum AO deleted {@code holdingOnRows}. It is listed apart from the gear's original keys
	 * only because it arrived a wave later: {@link #isOptionKey(String)} treats every passenger alike, and it must,
	 * because this one changes the most of any of them - with it on, {@link PriceService} fetches the wiki's traded
	 * feeds and an item that passes the five liquidity checks (T3's three and addendum V's two) is priced from them
	 * instead of from the guide table.
	 */
	static final String LIVE_PRICES_KEY = "livePrices";
	/**
	 * Addendum Y's carried switch (Y1), which landed as the fifth key of the same {@link ViewOptions} and is the
	 * fourth since addendum AO. Like the live switch it is listed apart from the gear's original keys only because
	 * it arrived later; {@link #isOptionKey(String)} treats them all alike. What it changes is what the bank VALUE is
	 * and which stacks are rows, never a band or an ordering - so the service is told and the panel re-rendered,
	 * and no fetch is made either way: the two containers behind it are read from the client, not from the wiki.
	 */
	static final String COUNT_INVENTORY_KEY = "countInventory";
	/**
	 * 1.0.9 part 3's Grand Exchange switch, the sixth key of the same {@link ViewOptions} - the player's offers
	 * counted and listed beside the bank's stacks. Listed apart only because it arrived later;
	 * {@link #isOptionKey(String)} treats every passenger alike. Like the carried switch it changes what the bank
	 * VALUE is and which stacks are rows, so the service is told and the panel re-rendered, and no fetch is made
	 * either way: the offers come from the client, not from the wiki.
	 */
	static final String COUNT_GRAND_EXCHANGE_KEY = "countGrandExchange";
	/** Release 1.2.4: the bonds switch's key. */
	static final String COUNT_BONDS_KEY = "countBonds";
	/**
	 * Addendum Z's three price presets (Z1), which landed as the fourteenth stored key and is the thirteenth since
	 * addendum AO - and the only one of this plugin's that
	 * holds free text: the three gp bands the fold's chips offer, written as one line of shorthand
	 * ({@code "100k, 1m, 10m"}). It takes a FOURTH {@code ConfigChanged} road ({@link #isPresetKey(String)})
	 * because it is neither of the other three things - it is not the filter (the band a chip applies is
	 * {@code gpMin} / {@code gpMax}, and those are untouched by an edit here), not a figure the service computes,
	 * and not a switch on the card - so nothing but the panel is told.
	 */
	static final String BAND_PRESETS_KEY = "bandPresets";
	/**
	 * Addendum AA's fold switch (AA1), which landed as the fifteenth stored key and is the fourteenth since
	 * addendum AO: whether the price fold - the chip strip the key
	 * above fills, over the Min / Max fields - stands open under the control row. It takes a FIFTH
	 * {@code ConfigChanged} road ({@link #isFoldKey(String)}) of the same shape as the fourth, and for the same
	 * reason: it is a piece of the sidebar's SHAPE and nothing else reads it. Not the filter - the fold is where a
	 * band is typed, never a bound, so closing it moves no row and {@code gpMin} / {@code gpMax} keep whatever was
	 * applied - and not a figure, so the service is never told.
	 */
	static final String FOLD_OPEN_KEY = "foldOpen";
	/**
	 * Addendum AU's start-tab setting, the sixteenth stored key: which of the sidebar's two tabs it opens on - since
	 * 1.1.0 part A the tab used LAST, written by the toggle's press and hidden from the settings page. It takes
	 * a SIXTH {@code ConfigChanged} road ({@link #isStartTabKey(String)}) of the fold's shape: it is a piece of the
	 * sidebar's SHAPE, so the panel is told and nobody else - not the filter, not a figure, and not
	 * the tab that is showing now.
	 */
	static final String START_TAB_KEY = "startTab";
	/**
	 * 1.0.9 part 5's setting, the eighteenth stored key and the only HIDDEN one: whether the Net Worth History tab
	 * shows the days recorded before 1.0.9, which did not count the Grand Exchange offers. It takes a road of its own
	 * ({@link #isLegacyKey(String)}) of the fold's shape: a piece of the sidebar's SHAPE, so the panel is told and
	 * the service never is - no figure is recomputed, only which days of the history are drawn.
	 */
	static final String INCLUDE_LEGACY_KEY = "includeLegacyHistory";
	/**
	 * 1.1.0 part B's two colours, the nineteenth and twentieth stored keys: the colour a rise and a fall are drawn in, on
	 * both tabs. They take a road of their own ({@link #isColourKey(String)}) of the fold's shape - the panel is told and the
	 * service never is, because what is drawn changes and no figure does.
	 */
	static final String UP_COLOUR_KEY = "upColour";
	static final String DOWN_COLOUR_KEY = "downColour";
	/**
	 * 1.1.0 part C's two keys, the twenty-first and twenty-second: whether the Net Worth History chart is drawn in one
	 * colour, and which. They take a road of their own ({@link #isChartKey(String)}), the colours' twin - the panel is told
	 * and the service never is.
	 */
	static final String SINGLE_CHART_KEY = "singleChartColour";
	static final String CHART_COLOUR_KEY = "chartColour";
	/**
	 * 1.1.0 part E's key, the twenty-third: whether the sidebar hides every gp amount and item quantity (the eye on the hero
	 * card). It takes a road of its own ({@link #isHideKey(String)}) of the fold's shape - the panel is told and the service
	 * never is, because what is drawn changes and no figure does.
	 */
	static final String HIDE_AMOUNTS_KEY = "hideAmounts";
	/**
	 * 1.1.0 part G's key, the twenty-fourth: whether the Items list shows its alch rows (the tick in the List options menu). It
	 * takes a road of its own ({@link #isAlchKey(String)}) of the same shape - the panel is told and the service never is, because
	 * which rows are listed changes and no figure does.
	 */
	static final String SHOW_ALCH_KEY = "showAlchRows";
	/**
	 * 1.1.0 part J's two HIDDEN keys, the twenty-fifth and twenty-sixth: the rise and the fall the colour presets' Slot 1
	 * holds. They take a road of their own ({@link #isSlotKey(String)}) of the colours' shape - the panel is told and the
	 * service never is, because what the Slot 1 row shows changes and no figure does.
	 */
	static final String SLOT_UP_KEY = "slotUpColour";
	static final String SLOT_DOWN_KEY = "slotDownColour";
	/**
	 * Release 1.2.1's three HIDDEN keys: how big the gp change and the percentage change are drawn on an Items row and how bright
	 * the gp change is (the List options menu's two bars and its box). They take a road of their own
	 * ({@link #isChangeTextKey(String)}) of the colours' shape - the panel is told and the service never is, because what is
	 * drawn changes and no figure does.
	 */
	static final String GP_SIZE_KEY = "gpChangeSize";
	static final String PCT_SIZE_KEY = "pctChangeSize";
	static final String GP_BRIGHTNESS_KEY = "gpBrightness";
	/**
	 * Release 1.2.1 part 2's four HIDDEN keys: the Net Worth History tab's own twins of the three above (day rows' gp size,
	 * percentage size and the gp figures' opacity, independent of the Items tab's) and the range its chart was left on. They take
	 * the same road ({@link #isHistoryKey(String)}) - the panel is told and the service never is, because what is drawn changes and
	 * no figure does.
	 */
	static final String HISTORY_GP_SIZE_KEY = "historyGpChangeSize";
	static final String HISTORY_PCT_SIZE_KEY = "historyPctChangeSize";
	static final String HISTORY_GP_OPACITY_KEY = "historyGpOpacity";
	static final String HISTORY_RANGE_KEY = "historyRange";
	/**
	 * Release 1.2.2 part 4's marker: whether the one-time move of a stored opacity of 55 to the new default of 69 has run for this
	 * profile ({@link #switchOpacityTo69()}). A RAW key in the group - no {@code @ConfigItem} declares it, on purpose: RuneLite's own Reset
	 * on the plugin's page writes every declared item's default back ({@code ConfigManager.setDefaultConfiguration}, override on), which
	 * would put a declared marker back to false and move the next 55 the player picks. An absent key is "not done", which is what a 1.2.1
	 * profile holds. It has no road of its own in {@link #onConfigChanged}: only start-up and a switch of RuneLite profile
	 * ({@link #onProfileChanged}) write it.
	 */
	static final String OPACITY_69_DONE_KEY = "opacity69Done";
	/** What the opacity default was in release 1.2.1: the value a 1.2.1 profile holds because RuneLite wrote the default there. */
	private static final int OPACITY_DEFAULT_IN_1_2_1 = 55;
	/**
	 * Addendum AH's hover switch, which release 1.2.0 deleted at the user's word (2026-10-08): the sidebar's hovers
	 * are always on. The key survives only as something to SWEEP: see {@link #unstickShowHoverText()}.
	 */
	static final String LEGACY_SHOW_HOVER_TEXT_KEY = "showHoverText";
	private static final Logger log = LoggerFactory.getLogger(BankPriceMovementPlugin.class);

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	/** 1.2.5: carries {@link BondHintOverlay}, the outline round the "View Your Bonds" buttons while the pouch hint is on. */
	@Inject
	private OverlayManager overlayManager;

	/**
	 * RuneLite's own window: {@code requestFocus()} is what its Notifier calls to hand the keyboard back to the game's
	 * canvas, and what the sidebar's text boxes use to let go of it ({@link BankPriceMovementPanel#setGameFocus}).
	 */
	@Inject
	private ClientUI clientUI;

	/**
	 * RuneLite's own colour picker factory, an injectable singleton (the settings page and the bundled plugins use it):
	 * the sidebar's "Up colour" and "Down colour" rows open its picker through {@link RuneLiteColourPicker}.
	 */
	@Inject
	private ColorPickerManager colorPickerManager;

	@Inject
	private ItemManager itemManager;

	/**
	 * RuneLite's shared client, with its interceptors: it refuses a call made on the client thread or the EDT
	 * and blocks non-LIVE hosts, which is exactly the discipline this plugin wants. A plugin may never build
	 * its own (Hub rule); {@link GuidePriceClient} only ever calls {@code enqueue} on it.
	 */
	@Inject
	private OkHttpClient okHttpClient;

	/** RuneLite's own Gson (nulls dropped). A Gson the plugin built for itself would be a Hub blocker. */
	@Inject
	private Gson gson;

	@Inject
	private ConfigManager configManager;

	/**
	 * RuneLite's single shared scheduler, bound in {@code RuneLiteModule.configure} as
	 * {@code bind(ScheduledExecutorService.class).toInstance(new ExecutorServiceExceptionLogger(
	 * Executors.newSingleThreadScheduledExecutor()))} (1.12.37, RuneLiteModule.java:128). Every fetch, every
	 * parse and every disk touch this plugin makes runs on it, so none of them can be on the client thread.
	 */
	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private BankPriceMovementConfig config;

	/**
	 * RuneLite's own developer-mode flag, bound in {@code RuneLiteModule.configure} as
	 * {@code bindConstant().annotatedWith(Names.named("developerMode")).to(developerMode)} (1.12.37,
	 * RuneLiteModule.java:120, from {@code RuneLite.java:224} = {@code --developer-mode} given AND no launcher
	 * version); the bundled plugins read it back with exactly this pair of annotations (BankTagsPlugin:150,
	 * ClueScrollPlugin:221). All it gates here is {@link BpmDevBridge}, the Effect Lab's command hook.
	 */
	@Inject
	@Named("developerMode")
	private boolean developerMode;

	/**
	 * The collaborators {@link #startUp()} builds and {@link #shutDown()} drops. Every one of them is WRITTEN on
	 * the EDT (PluginManager asserts it, clone PluginManager.java:405) and READ on another thread - {@code service}
	 * and {@code bankReader} by the client thread in the two game handlers, {@code panel} by whichever thread
	 * posts a {@code ConfigChanged} - and RuneLite's {@code EventBus} makes no happens-before promise between the
	 * two (its subscriber map is a plain field, clone EventBus.java:82: {@code register} is synchronized but
	 * {@code post} is not). So they are {@code volatile}, exactly as {@link #accountHash} and
	 * {@link #profileType} already were, or a handler could see a half-built plugin as {@code null} and silently
	 * drop the first capture. {@code navButton} is deliberately NOT here: it is touched on the EDT and nowhere
	 * else.
	 */
	private volatile PriceStore store;
	private volatile GuidePriceClient guide;
	/**
	 * Addendum T's traded feeds (T2), built here for the same reason {@link #guide} is: the Hub forbids a plugin
	 * making its own OkHttp client or Gson, so both are injected above and handed to a collaborator that only
	 * ever calls {@code enqueue}. It is given to {@link PriceService} at construction and cancelled by
	 * {@code service.stop()}, so this field is a handle for the lifecycle and nothing else reads it.
	 */
	private volatile TradedPriceClient traded;
	/** The wiki price history behind an open row's chart (release 1.3.0); asked only by a click, dropped by shutDown. */
	private volatile PriceHistoryClient priceHistory;
	private volatile BankReader bankReader;
	private volatile PriceService service;
	private volatile BankPriceMovementPanel panel;
	/**
	 * The kinds of trouble already raised this run (1.0.8's rule, kept): {@link #warn} writes a kind at WARN the first
	 * time and at DEBUG after, so a failure that repeats on every bank event is one line in the log. Cleared in
	 * {@link #startUp()}, because RuneLite reuses this instance across a disable and an enable.
	 */
	private final Set<String> warnedKinds = ConcurrentHashMap.newKeySet();
	/**
	 * The last snapshot this plugin PUBLISHED (Y2): the bank half a container event read, with whatever the
	 * player was carrying folded into it. It is what the Refresh hook re-stamps - the bank part is kept
	 * exactly as it was captured and only the carried part is read again, so pressing Refresh can never
	 * invent a bank the player has not opened.
	 *
	 * <p>Null until the first bank event of the session, and null again after {@code shutDown}; a Refresh
	 * before that one event does nothing at all, which is the honest answer - the rows on screen then came
	 * off disk ({@code PriceService.setLoggedIn}) and this class has never seen that bank's container.
	 * {@code volatile} for the reason every field above it is: written on the client thread and on the EDT
	 * ({@code shutDown}), read on the client thread.
	 */
	private volatile BankSnapshot lastBank;
	private NavigationButton navButton;
	/** The picture {@link #navButton} wears. EDT. */
	private SidebarIcon shownIcon;

	/**
	 * The logged-in account's identity, cached on the CLIENT thread whenever it is read there and used off it
	 * by the dev bridge's synthetic {@code bank=} (see {@link BpmDevBridge.Factory}). {@code volatile} because
	 * the writer is the client thread and the reader is the EDT.
	 */
	private volatile long accountHash;
	private volatile String profileType = RuneScapeProfileType.STANDARD.name();

	/**
	 * The last {@code (loggedIn, accountHash, profileType)} triple handed to {@link PriceService#setLoggedIn},
	 * so the same one is never sent twice. {@code LOGGED_IN} fires on every region change as well as on login -
	 * core's own XpTracker carries the comment and the same guard ({@code XpTrackerPlugin.java:183-187}) - and
	 * {@code setLoggedIn} short-circuits only when the held bank already belongs to that account, which is false
	 * for the whole of a session in which no bank has been opened. Without this, every zone crossing queued a
	 * disk read of a bank file that is usually not there, plus a publish, on RuneLite's single shared executor.
	 *
	 * <p>Written on the client thread (the handlers and the {@code startUp} seed) and reset on the EDT by
	 * {@link #startUp()}, because RuneLite reuses the plugin INSTANCE across a disable/enable - a memo left
	 * standing would swallow the first login of the next run, whose service is brand new and has been told
	 * nothing.
	 */
	private volatile boolean sentLoggedIn;
	private volatile long sentHash;
	private volatile String sentProfile = "";

	/**
	 * Non-null only while {@link #configPrefs()} is inside a write of its own - one {@code setConfiguration} call,
	 * which {@link #saveColour} marks (so {@code save}'s five, {@code saveHero}'s three and {@code saveOptions}' five
	 * are five, three and five marked writes, one after another on the one thread) - and
	 * it holds the thread making it.
	 * {@code ConfigManager} posts {@code ConfigChanged} SYNCHRONOUSLY, on the caller's own thread and only when
	 * the value really changed (clone ConfigManager.java:874-901), so a two-key change - "Clear price range"
	 * writes {@code gpMin} and {@code gpMax} - re-entered {@link #onConfigChanged} after the FIRST write and
	 * handed {@link PriceService} a filter half of which was still the old value. The widget that made the
	 * change has already applied it itself ({@code BankPriceMovementPanel.changeFilter}: {@code prefs.save} then
	 * {@code service.setFilter}; {@code setHeroVisibility}: {@code applyHeroVisibility} then
	 * {@code prefs.saveHero}), so the round trip is not merely early, it is redundant - on the hero road it was
	 * three more renders of the card per tick, two of them from a half-written config. The thread identity
	 * rather than a bare flag: an event genuinely raised elsewhere, on another thread, must still get through
	 * while this write is in progress.
	 */
	private volatile Thread prefsWriter;

	// ---------------------------------------------------------------- addendum AS: the bank hold

	/*
	 * Every field of the hold is written and read on the CLIENT thread - the game handlers, the start-up seed and
	 * the Refresh hook's hop all run there - and reset on the EDT by startUp and shutDown. They are volatile for
	 * that second writer, exactly as the fields above are, and because RuneLite reuses the plugin instance: a
	 * stale value from the last run must never be what a handler of the next one reads.
	 */

	/**
	 * AS: whether the bank interface is on screen - set by {@code WidgetLoaded} and cleared by {@code WidgetClosed}
	 * for {@link InterfaceID#BANKMAIN} (the gameval constant, never its value), by the end of a session, and by
	 * {@link #onGameTick}'s check that the interface is really still there. While it is set, a bank that has
	 * changed is HELD rather than read.
	 */
	private volatile boolean bankOpen;

	/**
	 * AS: the bank has changed since the last read and that read is waiting - for the close, a Refresh click with
	 * the bank open, or the end of the session (never for the client's exit, which drops it: see
	 * {@link #onClientShutdown}). Once set, every bank event only replaces the held slots (no fingerprint, no read),
	 * so a gear swap of thirty deposits costs thirty rounds of three array copies ({@link #hold}) and one read.
	 */
	private volatile boolean bankPending;

	/**
	 * AS: the last bank event's slots while {@link #bankPending}, with the account and profile they arrived under -
	 * the fallback of the one read when the client no longer has the container, and the whole of it at a logout.
	 * A COPY: {@code ItemContainer.getItems()} promises a non-null array, not a fresh one, and a hold that shared
	 * the client's array could change under this plugin after the event. Never the {@code ItemContainer} itself,
	 * which is a node in the client's own table and means nothing once the client unlinks it.
	 */
	private volatile Item[] heldItems;
	private volatile long heldHash;
	private volatile String heldProfile = "";

	/**
	 * AS: the inventory and the worn gear as they stood at that same bank event, copied the same way, and read by
	 * the one read ONLY when the client cannot vouch for the account any more - which is the logout flush. Whether
	 * the client still holds either container at {@code LOGIN_SCREEN} or {@code HOPPING} is not something this
	 * plugin can know, and a flush that read them as empty would save a bank with the player's whole outfit
	 * missing from it (addendum Y counts both). While the client can say who is playing it is asked instead: the
	 * containers are settled by the close, and this copy may be a packet old.
	 */
	private volatile Item[] heldInventory;
	private volatile Item[] heldWorn;

	/**
	 * 1.0.9 part 3: the player's Grand Exchange offers as the last {@code GrandExchangeOfferChanged} left them - a
	 * COPY ({@link ExchangeOffers} holds no client object), refreshed by {@link #onGrandExchangeOfferChanged} and by
	 * nothing else, and the figure the logout read uses when the client can no longer be asked
	 * ({@link #readBankOnce}). It is not part of the hold: the held copies exist because the bank container can be
	 * gone at the close, and this is already the freshest copy of the offers, kept across the hold.
	 *
	 * <p>Null until the first offer event of a run. A plugin switched on mid-session that has seen none has it null,
	 * so a logout read before any event counts no offer - which is today's figure, 0 - and the next bank read or
	 * Refresh, which ask the client, correct it. Cleared at the end of a session ({@link #endSession}) and at
	 * {@link #startUp()} / {@link #shutDown()} ({@link #resetBankHold}).
	 */
	private volatile ExchangeOffers lastOffers;
	/** Whether the "Your Bonds" screen is on show (release 1.2.4): set by its load, cleared by its close - the only time the pouch is read. */
	private boolean bondsOpen;
	/** The outline round the "View Your Bonds" buttons while the pouch hint is on (1.2.5); null outside startUp..shutDown. */
	private BondHintOverlay bondHint;
	/** A bond screen read threw (1.2.4): no bond screen is read again until the plugin starts again. */
	private boolean bondReadsOff;
	/** The last bond pouch pair handed to the service, and for whom (release 1.2.4); 0 / -1 before any. */
	private long pouchHandedKey;
	private int pouchHandedTradeable = -1;
	private int pouchHandedUntradeable = -1;

	/**
	 * AS: bank events held rather than read, and reads made, since startUp - the two counters the dev bridge echoes
	 * ({@code bpm state}: {@code panel.bank.heldEvents} / {@code reads}) so a live run can COUNT what a gear swap
	 * cost. Plugin-run totals, never reset by a close or a logout, so two readings of them can be subtracted.
	 */
	private volatile int heldEvents;
	private volatile int bankReads;

	/**
	 * 1.1.1: whether the one INFO line about bank placeholders that held a quantity has been written since startUp, so a
	 * client that sends them says so once and not on every bank read. Reset in {@link #startUp()}, because RuneLite
	 * reuses this instance across a disable and an enable.
	 */
	private volatile boolean placeholdersLogged;

	/**
	 * AS: {@link #fingerprint(Item[], Item[], Item[])} of the three containers the last read was made from - the
	 * bank, and the inventory and the worn gear it folded in - and the account and profile that read was stamped
	 * with. Null means there is nothing to compare with - no read since startUp - and the next bank event is then
	 * read whatever else is true: it is what puts a bank in front of the fingerprint at all, including the one
	 * RuneLite replays into a plugin switched on with the bank already open. The account and profile are part of
	 * the comparison so that an identical bank under another account (two empty banks are identical) can never pass
	 * for "unchanged".
	 *
	 * <p><b>It describes what the SERVICE holds for that account, which is why it may outlive a session</b> (plan AS
	 * 7.4). Every read stamps it, and so does the one other publish this plugin makes, the carried re-read of a
	 * Refresh ({@link #readCarriedOnClientThread}, which moves only its carried pair). A logout and a hop KEEP it:
	 * when the same account comes back the service still holds the bank it was given
	 * ({@code PriceService.setLoggedIn} reloads nothing for the account its bank belongs to), so the first bank open
	 * after a hop is compared rather than read and redrawn in front of the player; and when another account has been
	 * played in between, the service reloads THIS account's saved file, which is its last publish, carried half and
	 * all - unless that write failed, which the account's next change, or a Refresh click with the bank open, then
	 * puts right. It is replaced - the only way it is forgotten while the plugin runs - by the read of another
	 * account's (or profile's) first bank event, which can never match it and so is always read; startUp and
	 * shutDown clear it.
	 */
	private volatile Fingerprint lastFingerprint;
	private volatile long lastFingerprintHash;
	private volatile String lastFingerprintProfile = "";

	@Provides
	BankPriceMovementConfig provideConfig(ConfigManager configManager) {
		return configManager.getConfig(BankPriceMovementConfig.class);
	}

	// ---------------------------------------------------------------- lifecycle

	/**
	 * EDT (PluginManager asserts it). Everything is built with explicit constructor arguments - a Swing panel
	 * is never {@code @Inject}ed - and in dependency order, so nothing sees a half-built collaborator.
	 *
	 * <p>The last step hops to the client thread: RuneLite registers a plugin's {@code @Subscribe} handlers
	 * only AFTER {@code startUp} returns, so a plugin switched on mid-session would otherwise wait for the next
	 * login to learn who is playing. The BANK is not read there - RuneLite replays every cached container into
	 * the freshly started plugin by itself (see {@link #onItemContainerChanged}) - so the seed carries the login
	 * state and, since addendum AS, one yes-or-no about the bank INTERFACE: whether it is already on screen, which
	 * no {@code WidgetLoaded} will ever say to a plugin started in front of it.
	 */
	@Override
	protected void startUp() {
		// 1.0.8: the one INFO line of a run that names the build, so a client.log pasted into a bug report says which
		// plugin version and which RuneLite it came from.
		log.info("bank-portfolio-tracker: 2h Bank Portfolio Tracker {} starting on RuneLite {}", Version.CURRENT,
			RuneLiteProperties.getVersion());
		warnedKinds.clear();
		bondReadsOff = false;
		placeholdersLogged = false;
		// RuneLite reuses the plugin instance across a disable/enable, so last run's memo would swallow this
		// run's first login (the service below is a new one and has been told nothing).
		sentLoggedIn = false;
		sentHash = 0L;
		sentProfile = "";
		// AS, for the same reason: a hold, a fingerprint or a counter left by the last run would describe a bank
		// this run's service has never been given. shutDown clears them too; this does not depend on it having run.
		resetBankHold();
		// First, before anything reads the config: a profile written by the pre-addendum-K build still says
		// window=H24, which no longer names a constant (K9), and one written by any build from addendum AH to 1.1.2
		// may hold a showHoverText= whose item went the same way in 1.2.0. (The look= of the addendum-N build and
		// the holdingOnRows= of the builds up to addendum AN were swept here until release 1.2.2 took the sweeps out:
		// both items went before the first build the Hub served, so no player's profile holds either.)
		unstickWindow();
		unstickShowHoverText();
		// 1.2.2 part 4: the opacity default is 69 for everyone, 1.2.1 players included - before the panel reads it.
		switchOpacityTo69();
		// getPluginDirectory() is RuneLite's own: it answers a Filepath rooted at
		// ~/.runelite/plugin-data/bank-portfolio-tracker/, moves the legacy folder in on the first call, and
		// throws if the disk refuses. Handed over as a method reference rather than called here, so this method
		// itself does no disk work - the first call is made by sweepStaleFiles() below, on the executor, never
		// on the EDT that PluginManager runs startUp on (addendum AD).
		store = new PriceStore(gson, this::getPluginDirectory);
		// ...and the files that build left behind (K11). Disk work, so it goes to the executor rather than
		// holding the EDT that PluginManager runs startUp on.
		sweepStaleFiles();
		guide = new GuidePriceClient(okHttpClient, gson);
		// T2, and the same two injected collaborators as the line above: RuneLite's own OkHttp (with its
		// interceptors, its connection pool and its refusal to run on the client thread or the EDT) and RuneLite's
		// own Gson. Built unconditionally rather than behind the livePrices switch, because it makes no request of
		// its own - the service asks it for a feed only while the switch is on (T2), so a user who has turned live
		// prices off pays for this object and nothing else.
		traded = new TradedPriceClient(okHttpClient, gson);
		bankReader = new BankReader(itemManager);
		// The client thread is the service's one hop back into the game: ItemManager.getItemPriceWithSource
		// reads the item composition first (ItemManager.java:328-368, the composition at :339), so the guide price is a
		// client-thread read.
		service = new PriceService(guide, store, itemManager, clientThread, executor, System::currentTimeMillis,
			SwingUtilities::invokeLater, traded);
		// 1.1.0 part B: the colours a rise and a fall are drawn in, set BEFORE the panel builds so its first paint is in them.
		// A null colour - what a mock answers - is the built-in one. shutDown clears them: the palette is static, and a plugin
		// that is switched off must leave the next one's sidebar (and every other painter in this process) as it found it.
		Widgets.setMoveColours(config.upColour(), config.downColour());
		panel = new BankPriceMovementPanel(itemManager, service, configPrefs());
		priceHistory = new PriceHistoryClient(okHttpClient, gson, System::currentTimeMillis, SwingUtilities::invokeLater);
		panel.setPriceHistory(priceHistory);
		// ...and RuneLite's colour picker behind the menu's two colour rows (null manager = the rows do nothing).
		panel.setColourPicker(new RuneLiteColourPicker(colorPickerManager));
		// 1.0.9: a press in the sidebar that leaves a text box hands the keyboard back to the game, as a click on the
		// game does. RuneLite's own call, read from the field when the press happens (the panel never reaches for the
		// JVM's global focus manager, which the Hub refuses).
		panel.setGameFocus(() -> clientUI.requestFocus());
		// O2: the card opens showing exactly the figures the config names. The panel already asks the prefs
		// seam while it builds; this says it a second time, out loud, because applying the visibility it is
		// already in is a no-op and a card that flashed a figure the user had hidden would be the first thing
		// they saw.
		panel.applyHeroVisibility(heroFromConfig());
		// Q3, T1 and Y1, and said out loud here for the same reason as the line above: the gear's five switches
		// decide what the bank value COUNTS, which stacks are rows at all, what a row prints and which price
		// series a liquid item is read from, so the service and the panel both open on the stored answer
		// rather than on the value each of
		// them was built with - and a stored "live prices off" must reach the service before it starts, or the
		// first tick would fetch the traded feeds a user has switched off.
		ViewOptions options = optionsFromConfig();
		panel.applyOptions(options);
		// Z1, and the panel alone: the fold's three chips are whatever this profile last stored, so a user who
		// edited them in the gear menu - or by hand in RuneLite's settings - opens on their own bands rather than
		// on 100k / 1m / 10m for as long as it took the first ConfigChanged to arrive (there is none on a launch).
		// The service is deliberately not told: a preset decides what a chip OFFERS, never what the list contains.
		panel.applyPresets(presetsFromConfig());
		// AA1, and the panel alone again: the fold opens the way this profile last left it. Said out loud here for
		// the reason the four lines above are - the panel has already asked the prefs seam while it built, and this
		// is the statement that the STORED answer is the one it opens on. setFoldOpen and not pressFold: seeding is
		// not a press, and writing the value back over itself would be a config write on every launch.
		panel.setFoldOpen(foldOpenFromConfig());
		// AU, and the panel alone once more: the panel holds the tab this profile used last (1.1.0 part A) as the one to
		// remember. setStartTab and not pressStartTab, for setFoldOpen's reason - seeding is not a press and writes
		// nothing back.
		panel.setStartTab(startTabFromConfig());
		// 1.0.9 part 5, and the panel alone for the same reason: the History tab opens on the stored answer to "include
		// days before 1.0.9". setIncludeLegacy and not pressLegacy - seeding is not a press and asks nothing.
		panel.setIncludeLegacy(includeLegacyFromConfig());
		// 1.1.0 part E, and the panel alone: the eye opens the way this profile last left it. applyHideAmounts and not
		// pressHideAmounts - seeding is not a press and writes nothing back - and out loud, as the lines above are, because
		// the panel has already asked the prefs seam while it built and this is the statement that the STORED answer is the
		// one it opens on.
		panel.applyHideAmounts(hideAmountsFromConfig());
		// 1.1.0 part G, and the panel alone: the list opens with the alch rows in or out the way this profile left it.
		// applyShowAlchRows and not pressShowAlchRows, for the reason the eye's seed above is not a press.
		panel.applyShowAlchRows(showAlchFromConfig());
		service.setFilter(filterFromConfig());
		service.setOptions(options);
		// Y2 (b): the Refresh link's second job. PriceService owns the cooldown and the re-check; what it
		// cannot do is read an item container, so it runs this hook first and the two containers are read
		// here, on the client thread, exactly as the bank event reads them.
		service.setCarriedReader(this::rereadCarried);
		// AS: the Refresh link's THIRD job, and the only one it has while the bank is open - the one read of the
		// held bank, with no download and no cooldown. The panel decides which road a click takes (it knows whether
		// the bank is open from setBankHold); this hook only ever reads the bank, so it can never spend the price
		// re-check's cooldown on a local redraw.
		panel.setBankRefresh(this::refreshHeldBank);
		// Developer mode only (see BpmDevBridge): the Effect Lab's /bpm route drives this panel through it. A
		// Hub client binds developerMode false, so the handler stays null and nothing can reach the sidebar; the
		// handler's own code is in the test source set, which the dev launcher installs a factory from.
		if (developerMode && BpmDevBridge.factory != null) {
			// The plugin's own directory is handed over as it is, asked for only when a shot is taken.
			BpmDevBridge.handler = BpmDevBridge.factory.create(panel, service, gson, () -> accountHash,
				() -> profileType, this::getPluginDirectory, panel::isShowing);
		}
		navButton = navigationButton(sidebarIconFromConfig());
		clientToolbar.addNavigation(navButton);
		bondHint = new BondHintOverlay(client, this::bondHintWanted, () -> System.nanoTime() / 1_000_000L);
		overlayManager.add(bondHint);
		service.start();

		clientThread.invoke(() -> {
			// The fields are read HERE, on the client thread, not captured at startUp: a plugin switched off
			// again before the seed runs has nulled them, and the seed must then do nothing at all.
			Client c = client;
			PriceService s = service;
			if (c == null || s == null || c.getGameState() != GameState.LOGGED_IN) { return; }
			// Who is playing. The BANK deliberately is not read here: PluginManager calls
			// gameEventManager.simulateGameEvents(plugin) the moment startUp returns (clone
			// PluginManager.java:429-441), and that replays an ItemContainerChanged for EVERY cached container,
			// container 95 included, into this very plugin (clone GameEventManager.java:111-130, itself gated on
			// LOGGED_IN). Reading the container here as well captured, priced and SAVED the same bank twice on
			// every plugin start.
			sendLoggedIn(s, rememberAccount(), profileType);
			// AS: a bank that is ALREADY open sends no WidgetLoaded to a plugin switched on in front of it, so the
			// hold would never start for it. The client is asked the way core's own InventoryViewerOverlay asks
			// (clone InventoryViewerOverlay.java:79): the bank interface's root component exists exactly while the
			// interface is loaded. This seed runs before the replay described above (both are queued on the client
			// thread, this one first), and that replay is still READ, not held - nothing has been read in this run,
			// so there is no last read for a hold to differ from (see lastFingerprint). Only a YES is taken from
			// the probe: a no while the hold thinks the bank is open is onGameTick's to settle, down the close's own
			// road, so that a held change can never be dropped by a seed.
			boolean open = c.getWidget(InterfaceID.Bankmain.UNIVERSE) != null;
			log.debug("bank-portfolio-tracker: bank hold - plugin started with the bank open={}", open);
			if (open) {
				bankOpen = true;
				notifyBankHold();
			}
		});
	}

	/** The sidebar button wearing {@code icon} (EDT); its words, place and panel are always the same. */
	private NavigationButton navigationButton(SidebarIcon icon) {
		shownIcon = icon;
		return NavigationButton.builder()
			.tooltip("2h Bank Portfolio Tracker")
			.icon(NavIcon.create(icon))
			.priority(NAV_PRIORITY)
			.panel(panel)
			.build();
	}

	private SidebarIcon sidebarIconFromConfig() {
		SidebarIcon icon = config == null ? null : config.sidebarIcon();
		return icon == null ? SidebarIcon.DEFAULT : icon;
	}

	/**
	 * 1.4.0: the button wears the picture the setting names (EDT). A button's picture cannot change, so the button is
	 * swapped, and {@link IconSwap} opens the new one if the sidebar was showing. Nothing after {@link #shutDown()}.
	 */
	private void applySidebarIcon() {
		SidebarIcon wanted = sidebarIconFromConfig();
		if (navButton == null || panel == null || wanted == shownIcon) { return; }
		boolean showing = panel.isShowing();
		panel.closeMenus();
		NavigationButton old = navButton;
		navButton = navigationButton(wanted);
		new IconSwap<NavigationButton>(clientToolbar::removeNavigation, clientToolbar::addNavigation,
			clientToolbar::openPanel, () -> navButton, SwingUtilities::invokeLater).swap(old, navButton, showing);
	}

	/**
	 * EDT, and it runs even when {@link #startUp()} threw part way - so every step is null-guarded and the
	 * order is the reverse of the build.
	 */
	@Override
	protected void shutDown() {
		// First, and unconditionally: the panel this points at is about to be thrown away, and the lab's HTTP
		// thread can call in at any moment. A handler left by an earlier developer-mode run must go either way.
		BpmDevBridge.handler = null;
		// 1.1.0 part B: the colours are static (Widgets.move is), so they leave with the plugin.
		Widgets.setMoveColours(null, null);
		if (navButton != null) {
			clientToolbar.removeNavigation(navButton);
			navButton = null;
		}
		if (bondHint != null) {
			overlayManager.remove(bondHint);
			bondHint = null;
		}
		if (panel != null) {
			// AS: the Refresh hook points back at this plugin, whose fields are about to be cleared - dropped
			// before stop(), for the reason the carried reader below is dropped before the service's.
			panel.setBankRefresh(null);
			panel.setPriceHistory(null);
			panel.stop();
			panel = null;
		}
		if (priceHistory != null) {
			// Cancels what is in flight and drops the memory; a late answer is dropped when it lands.
			priceHistory.stop();
			priceHistory = null;
		}
		if (service != null) {
			// The hook points back at this plugin, whose fields are about to be nulled (Y2). Dropped before
			// stop() rather than after, so a Refresh racing the shutdown cannot reach a half-dropped plugin.
			service.setCarriedReader(null);
			// Never blocks: it cancels the schedules and sets a stopped flag so a fetch already in flight is
			// dropped when it lands.
			service.stop();
			service = null;
		}
		guide = null;
		// After service.stop(), which is what cancels the calls this client has in flight (it holds the same
		// instance). Nulling it first would leave the service holding the only reference and this class unable to
		// say what it built, which is the opposite of the order every other field here is dropped in.
		traded = null;
		bankReader = null;
		lastBank = null;
		store = null;
		// AS: the hold, its copies, its fingerprint and its counters. A held change is NOT read here: the read needs
		// the client thread, this is the EDT, and the service that would take it is already stopped. The change is
		// still in the client's bank - the replay reads it if the plugin is switched on again this session (nothing
		// has been read in that run, so the replay is never held), and the first bank event of a later one does.
		resetBankHold();
	}

	// ---------------------------------------------------------------- startUp housekeeping (K9, K11)

	/**
	 * K9. Clears {@code bankpricemovement.window} when what is stored there does not name a
	 * {@link MovementWindow} constant any more - which is every profile written before addendum K, where the
	 * three windows were H1 / H24 / D7 and the value on disk is "H24".
	 *
	 * <p><b>RuneLite repairs this by itself, and that is the point of the belt and braces</b> (corrected by the
	 * checker 2026-09-09; the original note here claimed the stale value survived the whole session, which the
	 * 1.12.37 clone does not bear out). {@code RuneLite.java:322} calls
	 * {@code pluginManager.loadDefaultPluginConfiguration(null)} BEFORE {@code startPlugins()} at :348, and that
	 * runs {@code ConfigManager.setDefaultConfiguration(config, false)} over every config proxy. Its
	 * {@code !override} branch reads the key back through {@code getConfiguration(group, key, type)}, which
	 * catches the {@code IllegalArgumentException} out of {@code Enum.valueOf} and answers null
	 * (ConfigManager.java:855-870), so the stale string counts as "not set" - the branch's own comment says
	 * "we will overwrite invalid config values with the default" (:1115-1124) - and the interface default is
	 * WRITTEN over it (:1137-1155). The same repair runs on a config-profile switch and when the Hub installs a
	 * plugin mid-session, both through {@code PluginManager.loadDefaultPluginConfiguration}. By the time this
	 * method reads the key it will normally say "D1" already.
	 *
	 * <p>The guard stays because it costs one read and depends on no ordering: it makes this plugin's own
	 * start-up self-sufficient rather than reliant on a repair that happens elsewhere in the client, and it
	 * spells the hazard out for the next reader. Do NOT clone it for other enum items on the strength of the
	 * repair being absent - it is not absent. What IS a real trap, and a separate one, is an item declared on a
	 * SUPER-interface: {@code setDefaultConfiguration} walks {@code getDeclaredMethods()} only, so such an item
	 * never gets a stored default at all and {@code ConfigPanel.createComboBox} then throws an uncaught NPE out
	 * of {@code Enum.valueOf(type, null)} - hence the flat-interface rule {@code BankPriceMovementConfigTest}
	 * guards.
	 *
	 * <p>Unsetting the key is what removes it here: {@code ConfigManager.unsetConfiguration} drops the value,
	 * invalidates the proxy cache and posts a {@code ConfigChanged} (ConfigManager.java:972-993), after which
	 * the interface default applies cleanly and the first chip click writes a current constant.
	 *
	 * <p><b>The test is {@code name()}, not a generous reading of the text.</b> The dev bridge's window parser (in
	 * the test source set) is generous on purpose - it folds "H24" and "1h" onto D1 so an old {@code /bpm} script
	 * keeps working - but generosity here would be wrong: what matters is whether {@code ConfigManager} can read
	 * the value back, and {@code ConfigManager} calls {@code Enum.valueOf}, which knows only the constant names. A
	 * string such a parser understands and {@code Enum.valueOf} does not is exactly the case this guard exists for.
	 *
	 * <p>Package-private so {@code BankPriceMovementWiringTest} can drive it with a mocked manager; the sweep
	 * itself is {@link #dropStoredKey}, which {@link #unstickShowHoverText()} shares.
	 */
	void unstickWindow() {
		dropStoredKey("window", BankPriceMovementPlugin::namesAConstant,
			"it is not one of the five windows this build knows, so the default ("
				+ MovementWindow.DEFAULT.name() + ") applies");
	}

	/**
	 * Release 1.2.0. Drops {@code bankpricemovement.showHoverText} if a profile still holds it. Addendum AH put the
	 * choice of whether the sidebar's hovers are shown at all behind that item; the user (2026-10-08) retired it,
	 * because every hover left is one short line and a switch to hide them was one setting more than the plugin
	 * needs - so the hovers are always on, and whichever of true or false a profile stored is a value with no item,
	 * no reader and no way for a user to clear it by hand (RuneLite's config panel only lists the items the
	 * interface declares). A profile that had turned the switch ON loses nothing by it: the hovers it asked for are
	 * on for everyone now.
	 *
	 * <p>Unlike {@link #unstickWindow()} this is housekeeping and not a repair: an orphaned key breaks nothing while
	 * it sits there, because nothing reads it any more. It goes anyway, with ONE line at INFO, so a profile that has been through the whole wave ends up
	 * holding exactly the keys this build declares - and so a future item that happened to reuse the name could
	 * never inherit a value from the deleted switch. It is the ACTIVE profile's key that goes, as it is for the
	 * other sweeps - {@code ConfigManager} reaches no other - so a profile the player switches to later is swept the
	 * first time the plugin starts under it. {@code ConfigManager.unsetConfiguration} drops the value, invalidates
	 * the proxy cache and posts a {@code ConfigChanged} (ConfigManager.java:972-993); that event's key is no longer
	 * one of ours (the key left {@link #isOptionKey(String)} with the item), so {@link #onConfigChanged} treats it as
	 * a filter change and re-applies the filter it already has, which is a no-op.
	 *
	 * <p>Package-private so {@code BankPriceMovementWiringTest} can drive it with a mocked manager; the sweep
	 * itself is {@link #dropStoredKey}. Nothing stored here is valid any more, so the test it passes refuses every
	 * value rather than naming one.
	 */
	void unstickShowHoverText() {
		dropStoredKey(LEGACY_SHOW_HOVER_TEXT_KEY, stored -> false,
			"release 1.2.0 made the sidebar's hovers always on, so the key has no item behind it any more");
	}

	/**
	 * The one sweep behind {@link #unstickWindow()} and {@link #unstickShowHoverText()}: read
	 * one stored key of this plugin's group, and unset it unless it is empty or {@code stillValid} accepts it.
	 * Both callers wanted the same five steps - read, ignore nothing-stored, test, say so once at INFO,
	 * unset - and every step of each
	 * has to survive a {@link ConfigManager} that is missing (a field never injected, as the unit tests leave it)
	 * or that throws, because this runs first thing in {@link #startUp()} and a failed sweep may not take the
	 * plugin down with it.
	 *
	 * @param key        the key inside {@link BankPriceMovementConfig#GROUP}
	 * @param stillValid whether a stored value is one this build can still read back; a key whose item is gone
	 *                   passes a test that accepts nothing
	 * @param why        the second half of the INFO line - why the value cannot stay
	 */
	private void dropStoredKey(String key, Predicate<String> stillValid, String why) {
		ConfigManager cm = configManager;
		if (cm == null) { return; }
		String stored;
		try {
			stored = cm.getConfiguration(BankPriceMovementConfig.GROUP, key);
		} catch (RuntimeException e) {
			log.debug("could not read the stored {}", key, e);
			return;
		}
		if (stored == null || stored.isEmpty() || stillValid.test(stored)) { return; }
		log.info("bank-portfolio-tracker: dropping the stored {} '{}' - {}", key, stored, why);
		try {
			cm.unsetConfiguration(BankPriceMovementConfig.GROUP, key);
		} catch (RuntimeException e) { log.debug("could not unset the stored {}", key, e); }
	}

	/**
	 * Release 1.2.2 part 4 (the user's 1a: the gp figures' default opacity is 69 for everyone, existing players included). RuneLite
	 * writes a missing default into the profile when a plugin loads ({@code ConfigManager.setDefaultConfiguration}), so every 1.2.1
	 * profile holds {@code gpBrightness} = 55 and {@code historyGpOpacity} = 55 as the OLD DEFAULT, indistinguishable from a choice;
	 * changing the interface's default alone would leave all of them at 55. So, ONCE per profile: when {@link #OPACITY_69_DONE_KEY}
	 * is not yet true, each of the two keys that holds exactly 55 is set to 69 - any other stored value is a choice and stays - and
	 * the marker is set. A player who later picks 55 keeps it, because the marker is already true. A fresh profile holds 69 (the new
	 * default) and only gets its marker. Runs first in {@link #startUp()}, before the panel reads the config, so the first paint is
	 * in 69; the writes post {@code ConfigChanged} before this plugin's handlers are registered, so nothing re-reads them. It runs again
	 * for the profile a switch lands on ({@link #onProfileChanged}), where the handlers ARE registered and the panel follows the writes.
	 *
	 * <p>Every step survives a {@link ConfigManager} that is missing or throws, as the sweeps beside it do: a failed switch is
	 * retried on the next start (the marker was not set) and may not take the plugin down. Package-private for the wiring test.
	 */
	void switchOpacityTo69() {
		ConfigManager cm = configManager;
		if (cm == null) { return; }
		try {
			if ("true".equals(cm.getConfiguration(BankPriceMovementConfig.GROUP, OPACITY_69_DONE_KEY))) { return; }
			for (String key : new String[]{GP_BRIGHTNESS_KEY, HISTORY_GP_OPACITY_KEY}) {
				if (String.valueOf(OPACITY_DEFAULT_IN_1_2_1).equals(cm.getConfiguration(BankPriceMovementConfig.GROUP, key))) {
					log.info("bank-portfolio-tracker: the stored {} was release 1.2.1's default, {} - now {}", key,
						OPACITY_DEFAULT_IN_1_2_1, ChangeText.DEFAULT_BRIGHTNESS);
					cm.setConfiguration(BankPriceMovementConfig.GROUP, key, ChangeText.DEFAULT_BRIGHTNESS);
				}
			}
			cm.setConfiguration(BankPriceMovementConfig.GROUP, OPACITY_69_DONE_KEY, true);
		} catch (RuntimeException e) {
			log.debug("could not switch the stored opacity to {}", ChangeText.DEFAULT_BRIGHTNESS, e);
		}
	}

	/**
	 * Part 4 review fix: the one-time opacity move for the profile RuneLite has just switched to. {@link #startUp()} covers only the
	 * profile active when the client starts, and in 1.13.4 {@code PluginManager.onProfileChanged} only refreshes the plugin list,
	 * starting or stopping a plugin whose enabled state differs between the two profiles - one enabled in both is NOT restarted, so a
	 * second 1.2.1 profile met in-session would stay at 55 until some later start found it active. {@code ConfigManager.switchProfile}
	 * posts this event last, after it has loaded the new profile and fired a {@code ConfigChanged} for each key that differed, so the
	 * read and the writes here are the new profile's and the panel follows them on {@link #onConfigChanged}'s ordinary road. The bus
	 * iterates the subscribers it held when the event was posted, so a plugin the same switch has just turned off is still called here:
	 * with no panel it is not running, and it writes nothing.
	 */
	@Subscribe
	public void onProfileChanged(ProfileChanged event) {
		if (panel != null) {
			switchOpacityTo69();
		}
	}

	/** Whether {@code stored} is the {@code name()} of a live {@link MovementWindow} - what ConfigManager needs. */
	private static boolean namesAConstant(String stored) {
		for (MovementWindow w : MovementWindow.values()) {
			if (w.name().equals(stored)) { return true; }
		}
		return false;
	}

	/**
	 * K11. Deletes what the pre-addendum-K build left in the plugin's data directory -
	 * {@code prices-latest.json} and the baselines of windows that no longer exist or that hold trade-era
	 * figures ({@link PriceStore#deleteStaleFiles()}). Files, so it runs on the executor: {@code startUp} is on
	 * the EDT and a disk sweep there would stutter the client's UI. Queued with {@code submit} rather than the
	 * executor's fire-and-forget method for the reason {@code PriceService.execute} gives: it keeps the word
	 * {@code execute} out of this package, so an eyeball scan against the Hub's forbidden
	 * {@code okhttp3.Call#execute()} is trivially clean. The machine check is signature-based over bytecode and
	 * would not have confused the two either way - do not contort other code to avoid a method NAME.
	 *
	 * <p><b>What the sweep must NOT take.</b> Addendum L added {@code revindex.json}, the guide page's revision
	 * history (L4) - about 232 days of {@code {revId, editSeconds, user, comment}}, the one file that lets a
	 * baseline be PICKED without a request. The sweep's rules are the two file names of the trade era plus
	 * {@code baseline-*.json}, so it cannot reach the index; deleting it would cost a needless refetch on every
	 * launch and, worse, leave every window without a baseline until that fetch landed. Its staleness is a
	 * six-hour refetch inside the service, never a deletion here.
	 *
	 * <p>The store is captured in a local rather than read from the field inside the task: the plugin may be
	 * switched off before the executor gets to it, and a sweep of a store that is about to be dropped is still
	 * harmless, while a null field would not be.
	 *
	 * <p>Package-private so {@code BankPriceMovementWiringTest} can drive it with a mocked store, rather than
	 * running the task startUp queued and deleting files out of the developer's own RuneLite directory.
	 */
	void sweepStaleFiles() {
		PriceStore s = store;
		if (s == null) { return; }
		executor.submit(() -> {
			try {
				int deleted = s.deleteStaleFiles();
				if (deleted > 0) {
					// "an older build" covers both sweep rules: the trade-price era K11 was written for, and any
					// baseline whose stored schema is below this build's (B028) - both are files whose fields do
					// not mean what this build would read them as.
					log.info("bank-portfolio-tracker: deleted {} stale price file(s) written by an older build",
						deleted);
				}
			} catch (RuntimeException e) { log.debug("stale-file sweep failed", e); }
		});
	}

	// ---------------------------------------------------------------- game events (client thread)

	/**
	 * CLIENT THREAD. Who is logged in, and only when that ANSWER changes: {@code LOGGED_IN} fires on every
	 * region change too, not just on login (core's XpTracker says so and guards on the account hash for the
	 * same reason, clone XpTrackerPlugin.java:183-187), and {@link PriceService#setLoggedIn} does real work
	 * every time it is told something new - it bumps the login generation and queues a bank load on RuneLite's
	 * shared executor. It short-circuits only when the bank it already holds belongs to that account, which is
	 * false for the whole of a session in which no bank has been opened, so an unguarded forward cost one
	 * pointless file read and one publish per zone crossing. See {@link #sentLoggedIn}.
	 */
	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		PriceService s = service;
		if (s == null) { return; }
		switch (event.getGameState()) {
			case LOGGED_IN:
				sendLoggedIn(s, rememberAccount(), profileType);
				break;
			case LOGIN_SCREEN:
			case HOPPING:
				// The rows stay on screen: the panel is useful at the Grand Exchange with the last bank in it.
				// LOADING is deliberately not here - it fires on every scene change, including one inside a
				// bank, and nothing this plugin holds is scene-bound.
				//
				// AS, and FIRST: the session is ending, and nothing promises a WidgetClosed on the way out, so it
				// is treated as the close. A change held with the bank open is read now, from the slots held at the
				// last bank event and under the account they arrived with - before the cached account and lastBank
				// are dropped below and before the service is told nobody is logged in, so the capture is stamped,
				// published and saved as that player's.
				endSession(event.getGameState());
				accountHash = 0;
				// Y2: the held snapshot belongs to the account that has just left. The ROWS stay on screen
				// (the panel keeps what the service published), but a Refresh from here must not re-stamp
				// somebody else's bank with this client's inventory.
				lastBank = null;
				sentLoggedIn = false;
				sentHash = 0L;
				sentProfile = "";
				s.setLoggedIn(false, 0, "");
				break;
			default:
				break;
		}
	}

	/**
	 * CLIENT THREAD. Tells the service this account is logged in unless it has been told exactly that already.
	 * The logged-OUT half is never deduplicated: it is one flag write inside the service, and a login screen
	 * that failed to reach it would leave the header saying the player is still online.
	 *
	 * @param s       the live service (never null; the caller has already copied the field)
	 * @param hash    {@code client.getAccountHash()} as {@link #rememberAccount()} just cached it
	 * @param profile the RuneScape profile type that went with it
	 */
	private void sendLoggedIn(PriceService s, long hash, String profile) {
		final String p = profile == null ? "" : profile;
		if (sentLoggedIn && hash == sentHash && p.equals(sentProfile)) { return; }
		sentLoggedIn = true;
		sentHash = hash;
		sentProfile = p;
		s.setLoggedIn(true, hash, p);
		s.setReferences(storedReferences());
	}

	/**
	 * The bank, read on the CLIENT thread - {@link BankReader#read} calls {@code ItemManager.canonicalize} and
	 * {@code getItemComposition}, both of which go through the client's cache and must not be touched from
	 * anywhere else.
	 *
	 * <p>RuneLite replays every cached container into a newly started plugin:
	 * {@code GameEventManager.simulateGameEvents(subscriber)} posts an {@code ItemContainerChanged} for each
	 * of {@code client.getItemContainers()} (clone GameEventManager.java:111-130), and PluginManager calls it
	 * for every plugin it starts, right after {@code startUp} returns (clone PluginManager.java:429-441). So a
	 * plugin switched on mid-session sees the bank the player opened earlier through this handler, with no
	 * special case anywhere - which is why {@link #startUp()}'s seed reads the login state only.
	 *
	 * <p><b>Two guards on the capture, and both are about WHOSE bank this is.</b> A capture is stamped with the
	 * account read a line later and is then persisted under it, so it must never be taken while the client
	 * cannot say who is playing: the replay above is gated on {@code LOGGED_IN}, but nothing gates a container
	 * event that arrives while the player is logging out or between accounts, and {@code Client.getAccountHash()}
	 * answers -1 before a login (clone {@code com/jagex/oldscape/pub/OAuthApi.java:30-32}) while this plugin
	 * spells "nobody" as 0. So: no capture unless the game state is {@code LOGGED_IN}, and none unless the hash
	 * is a real account ({@link BankSnapshot#isAccount}: anything but 0 and -1, a negative hash included - 1.0.10) -
	 * otherwise the previous player's stacks could be written over
	 * {@code bank-<this account>-<profile>.json}, or a capture filed as {@code bank--1-STANDARD.json} that no
	 * login will ever load.
	 *
	 * <p><b>Addendum AS: most bank events are not read at all.</b> Behind the two guards the inventory and the worn
	 * gear are taken from the client ONCE - the two containers a read folds in, at the same moment - and then, in
	 * this order:
	 * <ol>
	 * <li>A change is already HELD ({@link #bankPending}): the slots, with the carried pair beside them, replace
	 * the held ones and nothing else happens - the latest slots are what the one read falls back to, so even an
	 * event that happens to put the bank back as it was must replace an older held one.</li>
	 * <li>The bank, the inventory and the worn gear add up to the last read's
	 * ({@link #fingerprint(Item[], Item[], Item[])}, for this same account and profile): nothing to do. This runs
	 * whether the bank is open or not, so it is safe whichever of {@code WidgetLoaded} and the bank's first delivery
	 * arrives first - an unchanged trio costs three sums either way. The carried pair is compared because the read
	 * folds it in: while only the bank was, an unchanged bank skipped the inventory and worn re-read that every
	 * event made before addendum AS, and gear swapped between two visits stood in "Include inventory and worn
	 * gear" until a Refresh.</li>
	 * <li>The bank is open and there IS a last read to differ from: the change is held, the panel is told (it
	 * lights the Refresh link's glow), and the read waits for the close.</li>
	 * <li>Otherwise it is read now, as every event was before addendum AS - a change while the bank is not (yet)
	 * known to be open, or the first bank of the run or of another account, which has nothing to be compared with
	 * and which the sidebar may never have seen.</li>
	 * </ol>
	 *
	 * <p><b>The Grand Exchange offers ride along (1.0.9 part 3)</b> and are not part of the comparison: they are
	 * taken from the client in the same pass and folded into whatever read happens, but a bank, an inventory and a
	 * worn set that add up to the last read's are skipped even if an offer has moved since. An offer that fills, or
	 * is placed, with the bank closed therefore shows at the next read - the next bank close, or Refresh - not at
	 * once.
	 */
	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event) {
		PriceService s = service;
		BankReader reader = bankReader;
		Client c = client;
		if (s == null || reader == null || c == null) { return; }
		if (!BankReader.isBank(event)) {
			// 1.2.4, rule 3b: while "Your Bonds" is on show the inventory is followed; at any other time it is not read here.
			if (event != null && event.getContainerId() == InventoryID.INV && bondsOpen) {
				readCarriedOnClientThread();
			}
			return;
		}
		ItemContainer container = event.getItemContainer();
		if (container == null || c.getGameState() != GameState.LOGGED_IN) { return; }
		long hash = rememberAccount();
		if (!BankSnapshot.isAccount(hash)) {
			// 1.0.8: no longer silent. The client answers -1 before it has named the account; a bank event in that
			// window cannot be filed under anyone, so it is not read - and the player's sidebar then waits for the next
			// one. The line says so, once.
			droppedNoHash();
			return;
		}
		final String profile = profileType;
		Item[] items = container.getItems();
		// Y2 (a). The bank, and in the SAME pass the two containers the player is carrying: the client has them
		// cached on the very thread this handler runs on, so one event produces ONE snapshot with all three parts in
		// it rather than three publishes and three recomputes. They are taken whatever the "Include inventory and
		// worn gear" switch says, for the reason BankSnapshot.currencyGp is recorded whatever the cash switch says
		// (P1, Q4): a capture that held only what the switch of the day wanted would need a bank visit every time it
		// was flipped. Taken ONCE, here (addendum AS): the fingerprint compares them, the hold copies them and the
		// read folds them in, and all three have to describe the same moment.
		Item[] inventory = inventoryOf(c);
		Item[] worn = wornOf(c);
		ExchangeOffers offers = offersOf(c);
		if (bankPending) {
			hold(items, inventory, worn, hash, profile);
			log.debug("bank-portfolio-tracker: bank hold - bank event held (held events {})", heldEvents);
			notifyBankHold();
			return;
		}
		// The account and profile are compared as well as the sums: hash is a real account here, so a cleared
		// fingerprint (null, stamped 0) never matches, and neither does another player's identical bank.
		Fingerprint last = lastFingerprint;
		boolean readBefore = last != null && lastFingerprintHash == hash
			&& Objects.equals(lastFingerprintProfile, profile);
		if (readBefore && last.equals(fingerprint(items, inventory, worn))) {
			// Worded exactly as before the fingerprint took in the carried pair: docs/effect-lab.md (3.3, fact (c))
			// tells the live run to look for this line, and "unchanged" now means all three containers.
			log.debug("bank-portfolio-tracker: bank hold - bank event unchanged since the last read (open={}),"
				+ " skipped", bankOpen);
			return;
		}
		if (bankOpen && readBefore) {
			bankPending = true;
			hold(items, inventory, worn, hash, profile);
			log.debug("bank-portfolio-tracker: bank hold - a change while the bank is open, holding it (held events"
				+ " {})", heldEvents);
			notifyBankHold();
			return;
		}
		log.debug("bank-portfolio-tracker: bank hold - bank event read (open={}, first read for this account={}),"
			+ " ge slots {}", bankOpen, !readBefore, offers.slotsInUse());
		captureBank(items, inventory, worn, offers, hash, profile);
		notifyBankHold();
	}

	/**
	 * CLIENT THREAD. The one read of a bank (addendum AS, extracted from {@link #onItemContainerChanged}): the bank
	 * half through {@link BankReader#read}, the carried half folded in ({@link #carriedInto}), the snapshot kept as
	 * {@link #lastBank} and published through {@link PriceService#setBank(BankSnapshot)} - exactly what every bank
	 * event did before the hold - and then the two stamps the hold needs: the fingerprint of the three containers
	 * this read was made from (with the account and profile it is filed under) for the next event to be compared
	 * with, and one more on the reads counter.
	 *
	 * <p>It asks the client for nothing: every slot arrives as an argument, because its callers take them from
	 * different places - the event, the client's containers at the close, the slots held at the last event. So it
	 * never checks who is playing either; each caller has, before it got here. The fingerprint is stamped only after
	 * the publish, so a read that failed part way is never mistaken for one that landed, and it is taken over the
	 * very arrays the read was handed, so it describes exactly what was published.
	 *
	 * @param items     the bank's slots, as the container gave them (or a copy)
	 * @param inventory the inventory's slots to fold in; null reads as an empty inventory
	 * @param worn      the worn gear's slots; null reads as nothing worn
	 * @param offers    the Grand Exchange offers to fold in (1.0.9 part 3); null reads as none
	 * @param hash      the account the capture is stamped and saved under - a real one, checked by the caller
	 * @param profile   the RuneScape profile that goes with it
	 */
	private void captureBank(@Nullable Item[] items, @Nullable Item[] inventory,
		@Nullable Item[] worn, @Nullable ExchangeOffers offers, long hash, String profile) {
		PriceService s = service;
		BankReader reader = bankReader;
		if (s == null || reader == null) { return; }
		long now = System.currentTimeMillis();
		BankSnapshot snapshot;
		try {
			snapshot = carriedInto(reader, inventory, worn, offers, reader.read(items, hash, profile, now), now);
		} catch (RuntimeException e) {
			// 1.0.8: the safety net. The reader skips a slot it cannot read (BankReader.accept), so this is for what
			// it does not expect. Nothing is stamped - no fingerprint, no counter, no snapshot - so the next bank
			// event finds nothing to be equal to and tries again, and the sidebar is not told a bank was read that
			// was not.
			warn("bank-read", "bank-portfolio-tracker: the bank could not be read - will try again at the"
				+ " next bank event", e);
			return;
		}
		bankReads++;
		// 1.1.1: bank placeholders the reader dropped although they held a quantity (GitHub issue #1). RuneLite's own
		// bank code assumes the game sends 0, so this is how a real client tells us it does not: the count rides the
		// first read's line, and the first LATER read that finds one says so once - never one line per event.
		int placeholders = reader.placeholdersSkipped();
		if (bankReads == 1) {
			log.info("bank-portfolio-tracker: first bank read of the session: {} stacks, {} placeholders with a"
				+ " quantity skipped", stacks(snapshot), placeholders);
		} else if (placeholders > 0 && !placeholdersLogged) {
			placeholdersLogged = true;
			log.info("bank-portfolio-tracker: {} bank placeholders with a quantity skipped", placeholders);
		}
		lastBank = snapshot;
		s.setBank(snapshot);
		lastFingerprint = fingerprint(items, inventory, worn);
		lastFingerprintHash = hash;
		lastFingerprintProfile = profile;
	}

	/** How many stacks the bank half of a snapshot holds; 0 for no snapshot. */
	private static int stacks(@Nullable BankSnapshot snapshot) {
		return snapshot == null || snapshot.items == null ? 0 : snapshot.items.size();
	}

	/**
	 * A bank event that could not be filed under anyone: the client had not yet named the account (1.0.8). The first
	 * of the run is logged at WARN, the rest at DEBUG.
	 */
	private void droppedNoHash() {
		warn("no-hash", "bank-portfolio-tracker: a bank event arrived before the client named the account -"
			+ " not read");
	}

	/**
	 * Logs at WARN the first time {@code key} is raised in this run and at DEBUG every time after - the plugin's one
	 * rule for trouble that can repeat. {@code args} follow SLF4J's rule: a trailing exception is the throwable.
	 */
	private void warn(String key, String message, Object... args) {
		if (warnedKinds.add(key)) {
			log.warn(message, args);
		} else {
			log.debug(message, args);
		}
	}

	/**
	 * CLIENT THREAD. Folds what the player is CARRYING into a snapshot that already holds their bank (Y2):
	 * the inventory and the worn gear, handed over as the slots the caller took them from - the client
	 * ({@link #inventoryOf} / {@link #wornOf}, which answer null for a container the client has not cached) or,
	 * at a logout, the copies held beside the bank (addendum AS) - and, since 1.0.9 part 3, the items and coins in
	 * the player's Grand Exchange offers, the client's ({@link #offersOf}) or, at a logout, the last copy an offer
	 * event left ({@link #lastOffers}). A null is an empty list rather than a failure
	 * ({@link BankReader#readContainers}).
	 *
	 * <p>The one caller of {@code readContainers}, so the bank event, the Refresh hook and the hold's one read
	 * cannot drift apart. A reader that answers nothing leaves the snapshot exactly as it came in, which is what
	 * keeps the carried half additive: everything this wave adds can be absent.
	 *
	 * @param reader    the live reader (never null - the caller has copied the field)
	 * @param inventory the inventory's slots, or null
	 * @param worn      the worn gear's slots, or null
	 * @param offers    the Grand Exchange offers, or null for none
	 * @param bank      the bank half of the snapshot about to be published
	 * @param now       wall clock, stamped on the carried half
	 * @return {@code bank} with its carried half replaced, or {@code bank} itself when there is none to add
	 */
	@Nullable
	private static BankSnapshot carriedInto(BankReader reader, @Nullable Item[] inventory,
		@Nullable Item[] worn, @Nullable ExchangeOffers offers, @Nullable BankSnapshot bank,
		long now) {
		if (bank == null) { return null; }
		BankReader.Carried carried = reader.readContainers(inventory, worn, offers, now);
		return carried == null ? bank : bank.withCarried(carried);
	}

	/**
	 * CLIENT THREAD. The inventory's slots ({@code InventoryID.INV} = 93, Y2), or null when the client has not
	 * cached it. With {@link #wornOf}, the one place the two carried ids are named.
	 */
	@Nullable
	private static Item[] inventoryOf(Client c) { return itemsOf(c, InventoryID.INV); }

	/** CLIENT THREAD. The worn gear's slots ({@code InventoryID.WORN} = 94, Y2), or null likewise. */
	@Nullable
	private static Item[] wornOf(Client c) { return itemsOf(c, InventoryID.WORN); }

	/** CLIENT THREAD. One container's items, or null when the client has never cached that container. */
	@Nullable
	private static Item[] itemsOf(Client c, int containerId) {
		ItemContainer container = c.getItemContainer(containerId);
		return container == null ? null : container.getItems();
	}

	/**
	 * CLIENT THREAD. A copy of the player's eight Grand Exchange offers as the client holds them now (1.0.9 part 3),
	 * beside {@link #inventoryOf} / {@link #wornOf} and taken at the same moments. Never null: a client with no
	 * offers array, or only empty slots, answers {@link ExchangeOffers#EMPTY}.
	 */
	private static ExchangeOffers offersOf(Client c) { return ExchangeOffers.of(c.getGrandExchangeOffers()); }

	/**
	 * CLIENT THREAD. An offer was placed, filled, cancelled or collected - or the client is loading the eight slots
	 * after login, one event each (1.0.9 part 3). It keeps {@link #lastOffers} current and does NOTHING else: no
	 * read, no publish, no hold change and no fingerprint change, because a read and a redraw on every fill would
	 * cost the sidebar and the player what the bank hold exists to save them.
	 *
	 * <p><b>The known limit.</b> The offers are read at exactly the moments the inventory and the worn gear are -
	 * the bank event, Refresh, the bank's close, a Refresh click with the bank open, and the end of a session with a
	 * change held. An offer that fills, or is placed, with the bank closed therefore shows at the next of those, not
	 * at once. Moving items from the inventory into an offer between two reads leaves the reading as it was, which is
	 * the right figure: the items were counted as carried. The case this part fixes is the read taken while offers
	 * are open.
	 */
	@Subscribe
	public void onGrandExchangeOfferChanged(GrandExchangeOfferChanged event) {
		Client c = client;
		if (c == null) { return; }
		lastOffers = offersOf(c);
	}

	/**
	 * Y2 (b), the Refresh trigger: the hook {@link #startUp()} hands {@link PriceService#setCarriedReader}
	 * and {@code refreshNow()} runs before it re-checks the prices. Refresh is pressed on the EDT, and an
	 * item container may only be read on the client thread, so all this does is hop - the work is
	 * {@link #readCarriedOnClientThread()}.
	 *
	 * <p>Package-private so {@code BankPriceMovementWiringTest} can press it without a service.
	 */
	void rereadCarried() {
		ClientThread ct = clientThread;
		if (ct == null) { return; }
		ct.invoke(this::readCarriedOnClientThread);
	}

	/**
	 * CLIENT THREAD. Re-reads the inventory, the worn gear and the Grand Exchange offers (1.0.9 part 3) and
	 * republishes the STORED bank part with the fresh carried part (Y2). The bank half is never re-read: it is
	 * whatever the last container event captured, so a Refresh can move a row's quantity but can never invent stacks
	 * the player has not banked. The fingerprint's carried pair follows what this publishes, and the offers are not
	 * in it, so there is nothing of theirs to re-stamp there.
	 *
	 * <p>Nothing happens unless the client can say who is playing - the two guards
	 * {@link #onItemContainerChanged} uses, for the same reason: the republished snapshot keeps its stamps
	 * and {@link PriceService#setBank(BankSnapshot)} may persist it.
	 *
	 * <p><b>Which bank is re-stamped.</b> The session's last capture ({@link #lastBank}) when there has been
	 * one, and otherwise the snapshot the service loaded from DISK ({@link PriceService#bank()}) - which is
	 * what a player who has logged in and not yet opened a bank is looking at, carried half and all, as it was
	 * at their last bank visit. Refresh is one of the two moments Y2 promises will re-read what they are
	 * holding, so it has to reach that one too. A snapshot stamped with another account is left alone: it is
	 * not this player's bank, and a republish would file it under this one.
	 *
	 * <p>The publish is a no-op inside the service when the content has not moved
	 * ({@code BankSnapshot.sameContentAs}), so a Refresh pressed twice with nothing eaten in between costs
	 * one recompute and no write.
	 *
	 * <p><b>Not while a bank change is held (addendum AS).</b> The bank half this would re-stamp is then known
	 * to be out of date, while the inventory it would read is not: a player who has just deposited their whip
	 * holds it in neither half of such a snapshot, and it would be published and saved without it. The price
	 * re-check that runs this hook with the bank open is the gear menu's "Refresh prices now" (the Refresh LINK
	 * takes the hold's own road instead); the carried half it skips is read, with the bank, by the held change's
	 * one read at the close.
	 *
	 * <p><b>The hold's fingerprint follows what this publishes (addendum AS).</b> The fingerprint says which three
	 * containers the service's snapshot was made from, so that a bank event bringing the same three back is skipped
	 * ({@link #lastFingerprint}). This publish replaces the snapshot's carried pair, so it replaces the fingerprint's
	 * carried pair as well and keeps its bank sum - the bank half republished here is the one that read took. Left
	 * as it was, the fingerprint would still describe what the player carried at that read, and a player who went
	 * back to carrying exactly that before the next bank event would have the event skipped while the sidebar
	 * showed what they held at the Refresh. A fingerprint of another account or profile is left alone: it describes
	 * nothing this publish touched, and the comparison can never match it for this player anyway.
	 */
	void readCarriedOnClientThread() {
		PriceService s = service;
		BankReader reader = bankReader;
		Client c = client;
		if (s == null || reader == null || c == null) { return; }
		if (bankPending) {
			log.debug("bank-portfolio-tracker: bank hold - carried re-read skipped, a bank change is held");
			return;
		}
		if (c.getGameState() != GameState.LOGGED_IN) { return; }
		long hash = rememberAccount();
		if (!BankSnapshot.isAccount(hash)) { return; }
		final String profile = profileType;
		BankSnapshot cached = lastBank;
		BankSnapshot stored = cached != null ? cached : ownBank(s.bank(), hash);
		if (stored == null) { return; }
		// Taken once, like the bank event's pair: the same two arrays are folded in and re-stamped below.
		Item[] inventory = inventoryOf(c);
		Item[] worn = wornOf(c);
		ExchangeOffers offers = offersOf(c);
		BankSnapshot next = carriedInto(reader, inventory, worn, offers, stored, System.currentTimeMillis());
		if (next == null || next == stored) { return; }
		lastBank = next;
		s.setBank(next);
		Fingerprint last = lastFingerprint;
		if (last != null && lastFingerprintHash == hash && Objects.equals(lastFingerprintProfile, profile)) {
			lastFingerprint = last.withCarried(inventory, worn);
		}
	}

	/**
	 * The service's own snapshot when it is THIS account's and profile's, and null when it is anyone else's
	 * (Y2). Only the DISK fallback of {@link #readCarriedOnClientThread()} is asked this: {@link #lastBank} is
	 * a capture this plugin took and is dropped at {@code LOGIN_SCREEN} and {@code HOPPING}, so it can only
	 * ever belong to the player at the keyboard.
	 *
	 * <p>The service's can, for one window: a hop or a re-login bumps its login generation and the new
	 * account's bank is read from disk on the executor, so between the login and that read landing the
	 * service still holds the PREVIOUS account's snapshot. Re-stamping that one with this player's inventory
	 * would write their gear into someone else's bank file, which is keyed from the snapshot's own stamps.
	 *
	 * @param loaded the service's current bank, or null when it has none
	 * @param hash   the account hash just read from the client
	 */
	@Nullable
	private BankSnapshot ownBank(@Nullable BankSnapshot loaded, long hash) {
		if (loaded == null || loaded.accountHash != hash) { return null; }
		return profileType.equals(loaded.profileType == null ? "" : loaded.profileType) ? loaded : null;
	}

	// ---------------------------------------------------------------- addendum AS: the bank hold (client thread)

	/**
	 * CLIENT THREAD. The bank interface has loaded, so from here a bank that changes is held rather than read (see
	 * {@link #onItemContainerChanged}). Group {@link InterfaceID#BANKMAIN} - the gameval constant, the same test
	 * core's own Bank plugin makes to track its {@code bankOpen} (clone BankPlugin.java:307-328) - and nothing else:
	 * the deposit box, group storage and the bank imp have interfaces of their own and never send the bank
	 * container, so a visit to one of them is seen at the next real bank visit, exactly as before addendum AS.
	 *
	 * <p>The debug line is half of the instrument for a fact the plan could not settle from source: whether this
	 * arrives before or after the bank's first {@code ItemContainerChanged}. Beside the bank-event lines of
	 * {@link #onItemContainerChanged}, the client log shows which came first. The design does not depend on the
	 * answer: an unchanged bank costs a sum either way, and a changed one costs one read only while the bank is
	 * not yet known to be open.
	 */
	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event) {
		if (event.getGroupId() == InterfaceID.BOND_MANAGEMENT) {
			bondsOpen = true;
			return;
		}
		if (event.getGroupId() != InterfaceID.BANKMAIN) { return; }
		log.debug("bank-portfolio-tracker: bank hold - bank interface loaded (was open={}, pending={}, reads={})",
			bankOpen, bankPending, bankReads);
		if (!bankOpen) {
			bankOpen = true;
			notifyBankHold();
		}
	}

	/**
	 * CLIENT THREAD. The bank interface is closing, which is where the one read of a held change happens
	 * ({@link #closeBank}). {@link WidgetClosed#isUnload()} false is not a close: RuneLite's own javadoc gives it as
	 * "if the interface will be unloaded or if it will be immediately reloaded", and core's Bank Tags makes the same
	 * check before it tears its own bank state down (clone TabInterface.java:302, PotionStorage.java:141).
	 *
	 * <p>Instrumented at debug for the other two facts the source could not settle: that this arrives for every
	 * way a bank closes - the X, Esc, walking away, a teleport ({@link #onGameTick} catches any that it does not) -
	 * and whether the client still has the bank container at this moment (the one read logs which it used).
	 */
	@Subscribe
	public void onWidgetClosed(WidgetClosed event) {
		if (event.getGroupId() == InterfaceID.BOND_MANAGEMENT) {
			if (event.isUnload()) {
				bondsOpen = false;
				// 1.2.4, rule 3b: once more at the close, for an inventory event that came first or not at all.
				readCarriedOnClientThread();
			}
			return;
		}
		if (event.getGroupId() != InterfaceID.BANKMAIN) { return; }
		if (!event.isUnload()) {
			log.debug("bank-portfolio-tracker: bank hold - bank interface closed to be reloaded at once"
				+ " (unload=false), still open");
			return;
		}
		log.debug("bank-portfolio-tracker: bank hold - bank interface closed (pending={})", bankPending);
		closeBank("bank closed");
	}

	/**
	 * CLIENT THREAD. The belt to {@link #onWidgetClosed}'s braces: while the hold thinks the bank is open, one look
	 * per game tick at whether the bank interface is really still loaded - the component the start-up probe asks
	 * for. That a {@code WidgetClosed} arrives for EVERY way a bank closes is not something the RuneLite source can
	 * show (the client posts it), and a hold that missed its close would sit on a held change - and the panel on
	 * every publish - until the session ended. A close found this way takes the close's own road, and its debug line
	 * is the evidence that the event did not come.
	 *
	 * <p>Costs one field read per tick while the bank is shut, and one component lookup while it is open.
	 */
	@Subscribe
	public void onGameTick(GameTick tick) {
		if (bondsOpen && !bondReadsOff) {
			// 1.2.4 (rsbfox on the Hub pull request: the bond screen is being changed): a read that throws is reported once
			// and the bond screen is left alone until the plugin starts again; the saved pouch stands.
			try {
				readBondPouch();
			} catch (RuntimeException e) {
				bondReadsOff = true;
				log.warn("bank-portfolio-tracker: reading a bond screen failed; bond screens are not read until restart", e);
			}
		}
		if (!bankOpen) { return; }
		Client c = client;
		if (c == null || c.getWidget(InterfaceID.Bankmain.UNIVERSE) != null) { return; }
		log.debug("bank-portfolio-tracker: bank hold - the bank interface is gone and no close arrived for it,"
			+ " treating it as closed");
		closeBank("bank interface gone");
	}

	/**
	 * CLIENT THREAD. While the "Your Bonds" screen is open ({@link #bondsOpen}), one look per game tick at the bond pouch (release 1.2.4):
	 * the count of each bond in it, read off the screen ({@link BankReader#pouchCount}) and handed to the service
	 * only when it differs from the pair handed last for this account. Nothing is read, and nothing guessed, while the
	 * screen is shut; the count stands as of the last look, saved with the bank. Costs the client nothing while the
	 * screen is shut.
	 */
	private void readBondPouch() {
		Client c = client;
		PriceService s = service;
		if (c == null || s == null || c.getGameState() != GameState.LOGGED_IN) { return; }
		Widget tradeableColumn = c.getWidget(InterfaceID.BondManagement.BONDS_TRADEABLE);
		Widget untradeableColumn = c.getWidget(InterfaceID.BondManagement.BONDS_UNTRADEABLE);
		if (tradeableColumn == null || untradeableColumn == null) {
			bondsOpen = false;
			return;
		}
		Item[] inventory = inventoryOf(c);
		if (inventory == null) { return; }
		int tradeable = BankReader.pouchCount(tradeableColumn, ItemID.OSRS_BOND, bondsIn(inventory, ItemID.OSRS_BOND));
		int untradeable = BankReader.pouchCount(untradeableColumn, ItemID.OSRS_BOND_UNTRADEABLE,
			bondsIn(inventory, ItemID.OSRS_BOND_UNTRADEABLE));
		if (tradeable < 0 || untradeable < 0) { return; }
		long hash = rememberAccount();
		if (!BankSnapshot.isAccount(hash)) { return; }
		handPouch(s, hash, tradeable, untradeable);
	}

	/**
	 * CLIENT THREAD. Whether the pouch hint is on, by the panel's own rule ({@code Status.pouchUnread}): "Include bonds" is
	 * ticked and this account's held bank has never had its pouch read. Asked only while "Old School Bonds" is drawn.
	 */
	boolean bondHintWanted() {
		PriceService s = service;
		if (s == null || client == null || !s.options().countBonds()) { return false; }
		long hash = rememberAccount();
		BankSnapshot held = ownBank(s.bank(), hash);
		return held != null && BankSnapshot.isAccount(hash) && held.pouchAtMillis <= 0L;
	}

	/** One bond's count in the live inventory. */
	private static int bondsIn(Item[] inventory, int bondId) {
		int n = 0;
		for (Item item : inventory) {
			n += item != null && item.getId() == bondId ? item.getQuantity() : 0;
		}
		return n;
	}

	/** CLIENT THREAD. Hands a pouch pair to the service unless it is the pair handed last for this account. */
	private void handPouch(PriceService s, long hash, int tradeable, int untradeable) {
		long key = hash * 31L + Objects.hashCode(profileType);
		// The screen is the truth while it is open: a pair handed before is handed again when the held bank no longer says so,
		// or has never had a pouch read (an empty pouch is a read pouch; it clears the hint).
		BankSnapshot held = ownBank(s.bank(), hash);
		if (key == pouchHandedKey && tradeable == pouchHandedTradeable && untradeable == pouchHandedUntradeable
			&& (held == null || held.pouchAtMillis > 0L && held.pouchTradeable == tradeable
				&& held.pouchUntradeable == untradeable)) {
			return;
		}
		pouchHandedKey = key;
		pouchHandedTradeable = tradeable;
		pouchHandedUntradeable = untradeable;
		// A bond moved between the inventory and the pouch changes both; the inventory is read in the same pass.
		readCarriedOnClientThread();
		s.setPouch(hash, profileType, tradeable, untradeable, System.currentTimeMillis());
	}

	/**
	 * CLIENT THREAD. The bank has closed, or is gone: it is no longer open, a held change is read ONCE
	 * ({@link #readBankOnce}), the hold is dropped, and the panel is told in every case - the close is what puts its
	 * glow out and lets it draw what it kept back while the bank was open.
	 *
	 * @param why what closed it, for the client log
	 */
	private void closeBank(String why) {
		final boolean pending = bankPending;
		bankOpen = false;
		if (pending) {
			readBankOnce(why);
		}
		endHold();
		notifyBankHold();
	}

	/**
	 * CLIENT THREAD, from {@link #onGameStateChanged} at {@code LOGIN_SCREEN} and {@code HOPPING}: the session is
	 * over, which ends the hold whether or not a {@code WidgetClosed} said so first (the debug line's
	 * {@code open=true} is the evidence that it had not). A held change is read now, from the held slots - the
	 * client is no longer logged in, so {@link #readBankOnce} asks it for nothing.
	 *
	 * <p>The fingerprint is KEPT (plan AS 7.4), still stamped with the account it belongs to. Forgetting it here
	 * made the first bank open after every hop a read and a redraw in front of the player, for a bank that had not
	 * changed; why keeping it is safe is on {@link #lastFingerprint}. A login as anybody else cannot inherit it: the
	 * comparison names the account and the profile, so their first bank event is read.
	 *
	 * @param state the game state that ended the session, for the client log
	 */
	private void endSession(GameState state) {
		log.debug("bank-portfolio-tracker: bank hold - {} with the bank open={}, pending={}", state, bankOpen,
			bankPending);
		if (bankPending) {
			readBankOnce(state + " with a bank change held");
		}
		bankOpen = false;
		bondsOpen = false;
		endHold();
		// 1.0.9 part 3: the offers belong to the account that has just left, and the read above was the last that
		// could want them. Cleared AFTER it, so the logout read still sees them.
		lastOffers = null;
		notifyBankHold();
	}

	/**
	 * CLIENT THREAD. The one read of a held bank - at the close, a Refresh click with the bank open, and the end of a
	 * session (never the client's exit: see {@link #onClientShutdown}). Where the slots come from, in order:
	 * <ol>
	 * <li>the client's own bank container, while the client can say who is playing: the freshest there is, read
	 * under the account the client answers for;</li>
	 * <li>otherwise the slots held at the last bank event, under the account they arrived with - the case at a
	 * logout, and at a close if the client has already let the container go (the source cannot show which, so both
	 * are handled and the debug line says which was used).</li>
	 * </ol>
	 * The carried half follows the same rule: the client's two containers when the client vouches for that same
	 * account and profile, the copies held beside the bank otherwise - and so do the Grand Exchange offers (1.0.9 part
	 * 3), the client's own while it vouches, {@link #lastOffers} otherwise.
	 *
	 * @param why what asked for the read, for the client log
	 */
	private void readBankOnce(String why) {
		Client c = client;
		if (c == null) { return; }
		boolean loggedIn = c.getGameState() == GameState.LOGGED_IN;
		long liveHash = loggedIn ? rememberAccount() : 0L;
		final String liveProfile = profileType;
		if (BankSnapshot.isAccount(liveHash)) {
			ItemContainer live = c.getItemContainer(BankReader.BANK_CONTAINER_ID);
			if (live != null) {
				ExchangeOffers offers = offersOf(c);
				log.debug("bank-portfolio-tracker: bank hold - {}: read from the client's bank container, ge slots {}",
					why, offers.slotsInUse());
				captureBank(live.getItems(), inventoryOf(c), wornOf(c), offers, liveHash, liveProfile);
				return;
			}
		}
		Item[] items = heldItems;
		if (items == null) {
			log.debug("bank-portfolio-tracker: bank hold - {}: no bank container and nothing held, nothing read", why);
			if (loggedIn && !BankSnapshot.isAccount(liveHash)) {
				// The read wanted the live bank and the client would not name the account: the same drop as a bank
				// event's (1.0.8).
				droppedNoHash();
			}
			return;
		}
		final long hash = heldHash;
		final String profile = heldProfile;
		boolean vouched = BankSnapshot.isAccount(liveHash) && liveHash == hash
			&& Objects.equals(liveProfile, profile);
		// 1.0.9 part 3: the offers follow the carried pair's rule - the client's while it vouches for this account, the
		// last copy an offer event left when it cannot (the logout). Null, which a run that has seen no offer event
		// has, reads as none.
		ExchangeOffers offers = vouched ? offersOf(c) : lastOffers;
		log.debug("bank-portfolio-tracker: bank hold - {}: no bank container (logged in={}), read the {} slots"
			+ " held at the last bank event, ge slots {}", why, loggedIn, items.length,
			offers == null ? 0 : offers.slotsInUse());
		captureBank(items, vouched ? inventoryOf(c) : heldInventory, vouched ? wornOf(c) : heldWorn, offers, hash,
			profile);
	}

	/**
	 * The Refresh link's hook while the bank is open (addendum AS), handed to the panel by {@link #startUp()} and
	 * taken back by {@link #shutDown()}. It is pressed on the EDT, and a bank may be read on the client thread
	 * only, so all this does is hop - the read is {@link #captureHeldBank()}.
	 *
	 * <p>Package-private so {@code BankPriceMovementWiringTest} can press it without a panel.
	 */
	void refreshHeldBank() {
		ClientThread ct = clientThread;
		if (ct == null) { return; }
		ct.invoke(this::captureHeldBank);
	}

	/**
	 * CLIENT THREAD. A Refresh click with the bank open: the bank read ONCE, now ({@link #readBankOnce} - the
	 * client's container, or the held slots when it has none), the hold dropped so the glow goes out until the next
	 * change, and the panel told. It reads even with nothing held: the click is an explicit ask, and the carried
	 * half can have moved on since the last read without the bank itself changing.
	 *
	 * <p>What it deliberately does NOT do is anything the price Refresh does. It never calls
	 * {@link PriceService#refreshNow()} - so nothing is downloaded, and the 30 s manual cooldown, which is stamped
	 * inside that method and nowhere else, is never spent on a local redraw: a price Refresh straight after the bank
	 * closes is still served.
	 *
	 * <p>Package-private so {@code BankPriceMovementWiringTest} can run the hop's work directly.
	 */
	void captureHeldBank() {
		readBankOnce("Refresh with the bank open");
		endHold();
		notifyBankHold();
	}

	/**
	 * CLIENT THREAD. Keeps one bank event's slots as the held bank - COPIES of them, and of the inventory and the
	 * worn gear the handler took from the client at this same event ({@link #heldInventory}) - under the account and
	 * profile they arrived with, and counts the event. Three array copies of a few hundred references: the whole
	 * cost of an event while a change is held. The Grand Exchange offers are not copied here (1.0.9 part 3):
	 * {@link #lastOffers} is already the freshest copy of them and is kept across the hold.
	 */
	private void hold(@Nullable Item[] items, @Nullable Item[] inventory, @Nullable Item[] worn,
		long hash, String profile) {
		heldItems = copyOf(items);
		heldInventory = copyOf(inventory);
		heldWorn = copyOf(worn);
		heldHash = hash;
		heldProfile = profile;
		heldEvents++;
	}

	/** A shallow copy: {@link Item} is immutable, so the slots' own objects can be shared. Null stays null. */
	@Nullable
	private static Item[] copyOf(@Nullable Item[] items) { return items == null ? null : items.clone(); }

	/** Nothing pending and nothing held. The fingerprint and the counters are left as they are. */
	private void endHold() {
		bankPending = false;
		heldItems = null;
		heldInventory = null;
		heldWorn = null;
		heldHash = 0L;
		heldProfile = "";
	}

	/**
	 * EDT, from {@link #startUp()} and {@link #shutDown()}: the hold as a plugin that has seen no bank has it. The
	 * one place the fingerprint is forgotten outright, so the next bank event is read whatever it holds - the end of
	 * a session keeps it ({@link #endSession}), and another account's first read replaces it.
	 */
	private void resetBankHold() {
		bankOpen = false;
		bondsOpen = false;
		endHold();
		lastFingerprint = null;
		lastFingerprintHash = 0L;
		lastFingerprintProfile = "";
		lastOffers = null;
		heldEvents = 0;
		bankReads = 0;
		// Release 1.2.4: a new run's service has been handed no pouch, so the same count must be handed again.
		pouchHandedKey = 0L;
		pouchHandedTradeable = -1;
		pouchHandedUntradeable = -1;
	}

	/**
	 * CLIENT THREAD. Tells the panel where the hold stands - open, pending and the two counters - through
	 * {@code SwingUtilities.invokeLater}, with the four values taken HERE, so they always describe one moment.
	 * Called after every change of any of them, so neither the panel (which lights the glow and keeps its
	 * publishes back from the first two) nor the dev bridge (which echoes all four) is ever behind - and so the panel
	 * is told the same open/pending pair many times over and acts on changes of it only.
	 *
	 * <p>The panel is taken now, too: a notice queued before a shutDown lands on the stopped panel it was meant
	 * for, never on the one the next run builds.
	 */
	private void notifyBankHold() {
		BankPriceMovementPanel p = panel;
		if (p == null) { return; }
		final boolean open = bankOpen;
		final boolean pending = bankPending;
		final int held = heldEvents;
		final int reads = bankReads;
		SwingUtilities.invokeLater(() -> p.setBankHold(open, pending, held, reads));
	}

	/**
	 * AS: what one bank event's three containers add up to - the bank's slots, and the inventory and the worn gear as
	 * the client holds them at that event, each summed by {@link #slotSum} - so that an event bringing back exactly
	 * what this plugin last read can be dropped before anything is looked up. Pure and static: no
	 * {@code ItemManager}, no client, one small object, and the answer depends on nothing but each slot's (id,
	 * quantity) and which container it is in. About 840 slots for a full bank, a full inventory and a full set of
	 * gear: microseconds.
	 *
	 * <p><b>Why all three.</b> A read folds the inventory and the worn gear into the bank's snapshot (addendum Y), so
	 * an event that brings the same bank back beside a different inventory is a CHANGE of what the sidebar shows. A
	 * fingerprint of the bank alone skipped it, and gear swapped between two bank visits stood in "Include inventory
	 * and worn gear" until a Refresh.
	 *
	 * <p><b>Why three sums kept apart, and not one over all 840 slots.</b> {@code BankReader.readContainers} reads the
	 * inventory and the worn gear as two separate lists, so an item that moves from one container to another is a
	 * change even when nothing is gained or lost - and one sum cannot see it: equipping a whip in place of a dragon
	 * dagger puts the dagger into the inventory slot the whip left, so {@code f(whip)} moves from one container to the
	 * other and {@code f(dagger)} the opposite way, and the total does not move by a single bit. Kept apart, every
	 * such move is PROVEN to be seen rather than merely unlikely to be missed: a deposit, a withdrawal, an equip or an
	 * unequip changes, empties or removes one slot of the container the item leaves, and that always moves that
	 * container's sum (points 1 and 2 of {@link #slotSum}'s collision story). What can still be missed is a change of
	 * SEVERAL slots of every container it touches - a whole inventory deposited - and only if each of those sums
	 * cancels to the last bit at once.
	 *
	 * @param bank      a bank event's slots, as {@code ItemContainer.getItems()} gives them; may be null or hold nulls
	 * @param inventory the inventory's slots at that event ({@code InventoryID.INV}); null when the client has none
	 * @param worn      the worn gear's slots at that event ({@code InventoryID.WORN}); null likewise
	 * @return the three sums - equal for any two events whose containers hold the same slots, each in any order
	 */
	static Fingerprint fingerprint(@Nullable Item[] bank, @Nullable Item[] inventory,
		@Nullable Item[] worn) {
		return new Fingerprint(slotSum(bank), slotSum(inventory), slotSum(worn));
	}

	/**
	 * AS: the three sums {@link #fingerprint(Item[], Item[], Item[])} answers, one per container, compared as one
	 * value. Immutable, so the single volatile reference that holds the last read's ({@link #lastFingerprint})
	 * publishes all three at once.
	 */
	static final class Fingerprint {
		/** {@link BankPriceMovementPlugin#slotSum} of the bank's slots. */
		final long bank;
		/** {@link BankPriceMovementPlugin#slotSum} of the inventory's slots. */
		final long inventory;
		/** {@link BankPriceMovementPlugin#slotSum} of the worn gear's slots. */
		final long worn;

		Fingerprint(long bank, long inventory, long worn) {
			this.bank = bank;
			this.inventory = inventory;
			this.worn = worn;
		}

		/**
		 * The same bank beside another carried pair: what {@link BankPriceMovementPlugin#readCarriedOnClientThread}
		 * publishes, a fresh inventory and worn gear beside the bank half the last read took.
		 */
		Fingerprint withCarried(@Nullable Item[] inventorySlots, @Nullable Item[] wornSlots) {
			return new Fingerprint(bank, slotSum(inventorySlots), slotSum(wornSlots));
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) { return true; }
			if (!(other instanceof Fingerprint)) { return false; }
			Fingerprint that = (Fingerprint) other;
			return bank == that.bank && inventory == that.inventory && worn == that.worn;
		}

		@Override
		public int hashCode() {
			return 31 * (31 * Long.hashCode(bank) + Long.hashCode(inventory)) + Long.hashCode(worn);
		}
	}

	/**
	 * AS: what one container's slots add up to - one of the three sums of {@link #fingerprint(Item[], Item[], Item[])}
	 * (it was the whole fingerprint while that covered the bank alone). Pure and static, no allocation beyond the
	 * loop, and the answer depends on nothing but each slot's (id, quantity).
	 *
	 * <p><b>How.</b> Each slot's id and quantity are packed into one long - the id in the high half, the quantity's
	 * 32 bits in the low half, so a pair maps to one long and back - the long's complement goes through
	 * {@link #scramble}, a bijection of the 64-bit values, and the results are ADDED, wrapping. A null slot counts
	 * as an empty one (id -1, quantity 0) and a null array as an empty container, both of which {@link BankReader}
	 * reads to the same stacks anyway.
	 *
	 * <p><b>Why a sum, which cannot see where a slot is.</b> {@link BankReader} folds every container's slots into a
	 * map by canonical id and then sorts the stacks by name - the bank in {@code read}, the inventory and the worn gear
	 * in {@code readContainers} - so what it reads depends on WHICH slots a container holds and never on where they
	 * sit. A sum that saw the order would call the bank changed every time a stack was dragged into another tab, or
	 * the inventory every time two slots were swapped - and cost a read, or light the glow, for containers that read
	 * to the identical snapshot.
	 *
	 * <p><b>The collision story.</b> A collision is a CHANGED container taken for an unchanged one - the only failure
	 * that matters - and it is bounded three ways:
	 * <ol>
	 * <li>A change to ONE slot - a stack's quantity after a deposit or a withdrawal, a stack left as its placeholder,
	 * one item in a slot where another was, an empty slot filled or emptied - can never collide: the sum moves by
	 * {@code f(new) - f(old)} modulo 2^64, and f is a bijection, so that is zero only when the new slot is the old
	 * one.</li>
	 * <li>One slot ADDED or REMOVED - a new stack deposited, a stack withdrawn with no placeholder left - moves the
	 * sum by {@code f(that slot)}, which is zero for exactly one packed value; the complement taken before the
	 * scramble puts it at id -1 with quantity -1, a negative quantity no stack can have.</li>
	 * <li>Several slots at once - a whole inventory deposited - are missed only if their changes cancel to the last
	 * bit of a 64-bit sum: about one chance in 2^64 for the event. There is no birthday effect, because each event
	 * is compared with ONE fingerprint, the last read's, never with a pool of them.</li>
	 * </ol>
	 * The price of a miss is one event's update, never a wrong bank: the next event that differs, the close of a held
	 * change, a Refresh click with the bank open and the first bank of every run read the whole bank again. The
	 * opposite error - two containers that read the same but sum differently (an empty slot more or less, a
	 * placeholder moved) - costs one read that was not needed, which is what every event cost before addendum AS.
	 *
	 * @param items one container's slots, as {@code ItemContainer.getItems()} gives them; may be null or hold nulls
	 * @return the sum - equal for any two arrays that hold the same slots, in any order
	 */
	static long slotSum(@Nullable Item[] items) {
		long sum = 0L;
		if (items == null) { return sum; }
		for (Item item : items) {
			long id = item == null ? -1L : item.getId();
			long quantity = item == null ? 0L : item.getQuantity();
			sum += scramble(~((id << 32) | (quantity & 0xFFFF_FFFFL)));
		}
		return sum;
	}

	/**
	 * The finaliser of SplitMix64 (Steele, Lea and Flood, "Fast splittable pseudorandom number generators", 2014;
	 * the constants are Stafford's "Mix13"): two xor-shift-multiply rounds and a last xor-shift. It is a BIJECTION
	 * of the 64-bit values - an xor with the value's own right shift can be undone from the top bits down, and a
	 * multiplication by an odd constant has an inverse modulo 2^64 - which is the property the collision story of
	 * {@link #slotSum(Item[])} rests on; that it also spreads every input bit across the whole output is what makes
	 * a multi-slot miss as unlikely as a 64-bit coincidence. Package-private so the test can undo it.
	 */
	static long scramble(long value) {
		long z = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	// ---------------------------------------------------------------- config and shutdown

	/**
	 * The config panel and the sidebar are the same switch: a change made in RuneLite's own settings has to
	 * reach the widgets and the row list. {@code ConfigChanged} arrives on the AWT thread already in most
	 * cases, but not by contract, so the widget half hops explicitly; {@link BankPriceMovementPanel#applyFilter}
	 * writes nothing back, which is what keeps this from looping.
	 *
	 * <p>Addendum O's three show/hide keys take their own road (O2), as addendum N's deleted {@code look} key
	 * did. They are presentation: they change no row, no figure and no fetch, so they must NOT go down the
	 * filter path - that would hand {@link PriceService} an identical filter and make the whole list recompute
	 * because the user hid a number on the card.
	 *
	 * <p>Addendum Q's gear switches take a THIRD road (Q3), because they are neither of those things: the
	 * list they produce is the same list under the same band and the same ordering (so not the filter), but what
	 * the bank value counts and which stacks are rows at all do change (so not presentation). Addendum AO left
	 * two of that road's original three - {@code holdingOnRows} is gone, and with it the one passenger that only
	 * changed a reading. {@link PriceService#setOptions}
	 * recomputes the figures and {@link BankPriceMovementPanel#applyOptions} re-renders what is already on
	 * screen; no fetch is made either way, because nothing here asks for a price this build has not got.
	 *
	 * <p><b>Addendum T's live-price switch rides that third road as the fourth passenger</b> (T1), and is the one
	 * exception to the sentence above: turning it ON does ask for prices this build has not got, so
	 * {@code setOptions} starts the traded feeds as well as recomputing. Turning it off stops them. Nothing about
	 * that changes the shape of this handler - the switch is one field of the same {@link ViewOptions}, and
	 * {@link #isOptionKey(String)} answers true for its key.
	 *
	 * <p><b>Addendum Z's price presets take a FOURTH road</b> (Z1), the shortest of them: the three chips under
	 * the band button are drawn from {@code bandPresets} and nothing else reads it, so the panel is told and
	 * nobody else is. Not the filter road, which would rebuild the list for a change that moves no row - the band
	 * a chip APPLIES is {@code gpMin} / {@code gpMax}, two keys this one never writes; not the option road, which
	 * exists because those switches change what the figures are.
	 *
	 * <p><b>Addendum AA's fold takes a FIFTH of the same shape</b> (AA1): {@code foldOpen} says whether those
	 * chips and the two gp fields are on screen at all, which is the sidebar's shape and not its contents - so the
	 * panel is told and nothing else is, for exactly the reasons the fourth road exists. The two are separate
	 * because they answer different questions (what a chip offers; whether the chips are drawn) and because a
	 * reader may change either without the other.
	 *
	 * <p><b>A write the sidebar itself just made is skipped</b> (see {@link #prefsWriter}). {@code ConfigManager}
	 * posts this event synchronously, key by key, so a two-key change - "Clear price range" is {@code gpMin}
	 * then {@code gpMax} - would otherwise re-enter here after the first write and hand the service a filter
	 * built half from the new value and half from the old one, and the panel's own
	 * {@code service.setFilter(filter)} would then correct it a moment later. The widget has already applied the
	 * whole filter; there is nothing for the round trip to bring back. The card's three switches are written
	 * together too and are skipped for the same reason: the check item that was ticked has already painted the
	 * card, so an unguarded round trip only re-rendered it three more times.
	 */
	@Subscribe
	public void onConfigChanged(ConfigChanged event) {
		if (!BankPriceMovementConfig.GROUP.equals(event.getGroup())) { return; }
		if (Thread.currentThread() == prefsWriter) { return; }
		if (SIDEBAR_ICON_KEY.equals(event.getKey())) {
			SwingUtilities.invokeLater(this::applySidebarIcon);
			return;
		}
		if (isHeroKey(event.getKey())) {
			HeroVisibility hero = heroFromConfig();
			toPanel(card -> card.applyHeroVisibility(hero));
			return;
		}
		if (isOptionKey(event.getKey())) {
			// Q3's third road, and since addendum T, addendum Y and 1.0.9 part 3 all five view switches take it.
			// Not the filter's: not one of them touches the gp band or the sort, so handing PriceService an
			// identical RowFilter would be a lie about what changed. Not the hero's either: the cash, untradeable
			// and carried switches change what the SUMS are and which stacks are rows at all, so the service is
			// told first (it recomputes and publishes) and the panel is re-rendered for the half that is pure
			// painting - the card and the menu's ticks - which must not wait for a publish that may be a fetch away.
			ViewOptions options = optionsFromConfig();
			PriceService withOptions = service;
			if (withOptions != null) {
				withOptions.setOptions(options);
			}
			toPanel(view -> view.applyOptions(options));
			return;
		}
		if (isPresetKey(event.getKey())) {
			// Z1's FOURTH road, and the shortest of the four: the three chips under the band button are a panel
			// matter from end to end. Not the filter's road - the band those chips apply is gpMin / gpMax, which
			// this key does not touch, so handing PriceService a filter it already holds would rebuild the whole
			// list because a user renamed a chip. Not the option road either: nothing here changes a figure, so
			// there is nothing for the service to recompute. The boxes' own write comes back this way only when
			// it was not this thread's (see prefsWriter) - the gear menu has already applied the value itself.
			BandPresets presets = presetsFromConfig();
			toPanel(chips -> chips.applyPresets(presets));
			return;
		}
		if (isFoldKey(event.getKey())) {
			// AA1's FIFTH road, the fourth's twin: the price fold is a piece of the sidebar's shape, so the panel
			// is told and nobody else. Not the filter's road - the fold is where a band is TYPED, not a bound, so
			// a list rebuilt because the user folded the controls away would be work done for a change that moves
			// no row. Not the option road: no figure is recomputed. The band button's own press comes back this
			// way only when it was not this thread's (see prefsWriter), the press having already moved the header.
			boolean open = foldOpenFromConfig();
			// setFoldOpen and not pressFold: this IS the config, so writing it back would be a round trip that
			// says nothing, and on the settings page's own write it would be a second write of the same value.
			toPanel(shape -> shape.setFoldOpen(open));
			return;
		}
		if (isStartTabKey(event.getKey())) {
			// AU's SIXTH road, the fold's twin: the start tab is the sidebar's shape and is read only when a panel is
			// built, so the panel is told and nobody else - no figure is recomputed, no list is asked for, and the
			// tab that is showing does not change.
			SidebarView tab = startTabFromConfig();
			// setStartTab and not pressStartTab: this IS the config, so writing it back would say nothing.
			toPanel(shape -> shape.setStartTab(tab));
			return;
		}
		if (isLegacyKey(event.getKey())) {
			// 1.0.9 part 5's road, the fold's twin: whether the History tab shows the days before 1.0.9 is the
			// sidebar's shape, so the panel is told and nobody else. No figure is recomputed - the days were read
			// from the file long ago and only which of them are drawn changes - so the service is never told.
			boolean include = includeLegacyFromConfig();
			// setIncludeLegacy and not pressLegacy: this IS the config, so writing it back would say nothing, and
			// pressLegacy would ask the reader the question again for a change they already answered.
			toPanel(shape -> shape.setIncludeLegacy(include));
			return;
		}
		if (isColourKey(event.getKey())) {
			// 1.1.0 part B's road, the fold's twin: the colour a rise and a fall are drawn in is the sidebar's look, so
			// the panel is told and nobody else - no figure is recomputed, so the service never is. Both colours are read
			// whichever one changed: the panel takes the pair, and the one that did not change comes back as it was.
			Color up = upColourFromConfig();
			Color down = downColourFromConfig();
			// applyMoveColours and not the picker's own path: this IS the config, so writing it back would say nothing.
			toPanel(look -> look.applyMoveColours(up, down));
			return;
		}
		if (isSlotKey(event.getKey())) {
			// 1.1.0 part J's road, the colours' twin: Slot 1's pair is the sidebar's look, so the panel is told and nobody
			// else - no figure is recomputed, so the service never is. Both keys are read whichever one changed.
			Color up = slotUpFromConfig();
			Color down = slotDownFromConfig();
			// applySlotColours and not the menu's own save: this IS the config, so writing it back would say nothing.
			toPanel(look -> look.applySlotColours(up, down));
			return;
		}
		if (isChangeTextKey(event.getKey()) || isHistoryKey(event.getKey())) {
			// Release 1.2.1's road, the colours' twin: how the change figures are drawn is the sidebar's look, so the panel
			// is told and nobody else - no figure is recomputed, so the service never is. Part 2's four History keys ride it:
			// every setting of both tabs and the chart's range are read whichever key changed, and each is applied whole - the
			// ones that did not change come back as they were, which the panel treats as nothing to redraw.
			ChangeText text = changeTextFromConfig();
			ChangeText historyText = historyTextFromConfig();
			BankHistoryRange range = historyRangeFromConfig();
			// apply* and not the menus' own presses: this IS the config, so writing it back would say nothing.
			toPanel(look -> {
				look.applyChangeText(text);
				look.applyHistoryText(historyText);
				look.setHistoryRange(range);
			});
			return;
		}
		if (isChartKey(event.getKey())) {
			// 1.1.0 part C's road, the colours' twin: the chart's colour is the sidebar's look, so the panel is told and
			// nobody else - no figure is recomputed, so the service never is. Both keys are read whichever one changed: the
			// panel takes the switch and the colour together, and the one that did not change comes back as it was.
			boolean single = singleChartFromConfig();
			Color colour = chartColourFromConfig();
			// applyChartColour and not the menu's own path: this IS the config, so writing it back would say nothing, and
			// the menu's tick would bring the History tab into view for a change made on the settings page.
			toPanel(look -> look.applyChartColour(single, colour));
			return;
		}
		if (isHideKey(event.getKey())) {
			// 1.1.0 part E's road, the fold's twin: whether the amounts are hidden is the sidebar's look, so the panel is told
			// and nobody else - no figure is recomputed, so the service never is.
			boolean hide = hideAmountsFromConfig();
			// applyHideAmounts and not the eye's own press: this IS the config, so writing it back would say nothing, and
			// pressing would flip a switch the settings page just set.
			toPanel(look -> look.applyHideAmounts(hide));
			return;
		}
		if (isAlchKey(event.getKey())) {
			// 1.1.0 part G's road, the fold's twin: whether the list shows its alch rows is the sidebar's look, so the panel is
			// told and nobody else - no figure is recomputed, so the service never is.
			boolean show = showAlchFromConfig();
			// applyShowAlchRows and not the menu's own press: this IS the config, so writing it back would say nothing.
			toPanel(look -> look.applyShowAlchRows(show));
			return;
		}
		RowFilter filter = filterFromConfig();
		toPanel(p -> p.applyFilter(filter));
		PriceService s = service;
		if (s != null) {
			s.setFilter(filter);
		}
	}

	/**
	 * Hands the panel what {@link #onConfigChanged} has just read, on the event dispatch thread - the value was read on
	 * the event thread before this call, and the panel is read here, after it. No panel yet (or any more): nothing.
	 */
	private void toPanel(Consumer<BankPriceMovementPanel> apply) {
		BankPriceMovementPanel view = panel;
		if (view != null) {
			SwingUtilities.invokeLater(() -> apply.accept(view));
		}
	}

	/**
	 * The client never calls a plugin's {@code shutDown} on exit, so the last bank and the last price maps
	 * would be lost with the writes still queued on the executor. {@code ClientShutdown.waitFor(Future)} adds
	 * a future the client drains before it goes (clone ClientShutdown.java:41-45); {@code service.flush()} is
	 * the pending store writes.
	 *
	 * <p><b>Addendum AS: a bank change still HELD is NOT read here</b> (plan AS 7.4), and but for one debug line
	 * this is the handler it was before the hold. Reading it would mean queuing the read on the client thread and
	 * handing the client its future to wait for - and the client waits up to ten seconds in all for the futures it
	 * is handed before it stops the game (clone ClientUI.java:798-819 and ClientShutdown.java:46-71, tag
	 * runelite-parent-1.12.37), so a game thread that never ran the task would hold the exit up for all ten, at the
	 * one moment the user is waiting for the window to go. The Hub's author rules ask that a plugin never block its
	 * way out ({@code templateplugin/AGENTS.md}: never block in {@code startUp()} or {@code shutDown()}), and that
	 * is this fault in its worst form. So the change is dropped with the process, with one debug line saying so: the
	 * saved file keeps the bank as it was last read, and the next launch reads the bank again at its first bank
	 * open - a new run has no fingerprint to skip that event against.
	 */
	@Subscribe
	public void onClientShutdown(ClientShutdown event) {
		PriceService s = service;
		if (s == null) { return; }
		if (bankPending) {
			log.debug("bank-portfolio-tracker: bank hold - client closing with a bank change held ({} held events):"
				+ " not read, the next launch reads the bank at its first bank open", heldEvents);
		}
		event.waitFor(s.flush());
	}

	// ---------------------------------------------------------------- config <-> filter

	/** The five stored keys as one immutable filter; the panel's {@code Prefs.load} and the startup value. */
	RowFilter filterFromConfig() {
		return new RowFilter(config.gpMin(), config.gpMax(), config.sortMode(), config.sortDescending(),
			config.window());
	}

	/**
	 * The last three stored keys (O2) as one immutable value, kept OUT of {@link RowFilter} for the reason
	 * {@link HeroVisibility} gives: a filter says what the list CONTAINS, and these three say only what the
	 * card paints. The panel's {@code Prefs.loadHero} and the value {@link #startUp()} opens the card with.
	 */
	HeroVisibility heroFromConfig() {
		return HeroVisibility.of(config.showBankValue(), config.showBankMoveGp(), config.showBankMovePct());
	}

	/** Whether a {@code ConfigChanged} key is one of addendum O's three switches (O2). */
	static boolean isHeroKey(@Nullable String key) {
		return SHOW_VALUE_KEY.equals(key) || SHOW_GP_KEY.equals(key) || SHOW_PCT_KEY.equals(key);
	}

	/**
	 * The settings menu's five stored keys (Q3, T1, Y1, 1.0.9 part 3) as one immutable value - the plugin's only
	 * reader of {@code countCash} / {@code countUntradeables} / {@code livePrices} / {@code countInventory} /
	 * {@code countGrandExchange} / {@code countBonds}, and so the one place the config and {@link ViewOptions}
	 * are put in step. The panel's {@code Prefs.loadOptions}, the value {@link #startUp()} opens on, and what
	 * {@link #onConfigChanged} rebuilds when one of the five is written anywhere. Addendum AO took a sixth,
	 * {@code holdingOnRows}, off this list and out of the group altogether (AO1), and release 1.2.0 a seventh,
	 * {@code showHoverText} (swept by {@link #unstickShowHoverText()}).
	 *
	 * <p>It must name every field of {@link ViewOptions}, and the value has no shorter constructors to default one
	 * (addendum AO): a constructor that defaulted {@code livePrices} or {@code countInventory} to on would be right
	 * for a caller that predates addendum T or Y and wrong here - it would make the stored switch unreadable, so that
	 * a user who turned live prices (or the carried items) off in RuneLite's settings got them back on the next
	 * launch. {@code BankPriceMovementWiringTest} pins the five-way round trip.
	 */
	ViewOptions optionsFromConfig() {
		return new ViewOptions(config.countCash(), config.countUntradeables(), config.livePrices(),
			config.countInventory(), config.countGrandExchange(), config.countBonds());
	}

	/**
	 * Whether a {@code ConfigChanged} key is one of the gear menu's view switches - addendum Q's two remaining
	 * ones (Q3; the third, {@code holdingOnRows}, went with addendum AO and is not answered here), addendum T's
	 * live-price switch (T1), addendum Y's carried switch (Y1) or 1.0.9 part 3's Grand Exchange switch, which ride
	 * the same road for the
	 * same reason: they are neither a filter (no gp band changes, and no ordering) nor presentation (what a live
	 * row's unit, "then" and move figures ARE changes, and so does the bank value built out of them, and so does
	 * the quantity of a stack the player is half carrying), so the service is told and the panel is re-rendered,
	 * exactly as for {@code countCash}. Addendum AH's hover switch rode here as a sixth until release 1.2.0 deleted
	 * it ({@link #unstickShowHoverText()}): its key is no longer one of this road's, any more than {@code holdingOnRows}
	 * is.
	 */
	static boolean isOptionKey(@Nullable String key) {
		return COUNT_CASH_KEY.equals(key) || COUNT_UNTRADEABLES_KEY.equals(key)
			|| LIVE_PRICES_KEY.equals(key) || COUNT_INVENTORY_KEY.equals(key)
			|| COUNT_GRAND_EXCHANGE_KEY.equals(key) || COUNT_BONDS_KEY.equals(key);
	}

	/**
	 * The fourteenth stored key as the value the fold's chips are drawn from (Z1) - the plugin's only reader of
	 * {@code bandPresets}, and so the one place the config line and {@link BandPresets} are put in step. The
	 * panel's {@code Prefs.loadPresets}, the value {@link #startUp()} seeds the chips with, and what
	 * {@link #onConfigChanged} rebuilds when the line is written anywhere.
	 *
	 * <p><b>Anything it cannot read is {@link BandPresets#DEFAULT}</b> (Z1), never null and never a throw. The
	 * key holds free text - a user may type into the settings page directly, and a profile may have been
	 * hand-edited - so "1m" alone, "a, b, c", "1m, 1m, 10m" and an empty string all arrive here as easily as a
	 * line this plugin wrote. A fold with no chips would be a dead control the user could not repair from the
	 * sidebar, so the three defaults stand in instead and the boxes at the foot of the gear menu print them, ready
	 * to be corrected. Nothing is written back on that path: the stored text is left exactly as the user typed it
	 * until they save a line that parses.
	 */
	BandPresets presetsFromConfig() {
		BandPresets stored = BandPresets.parse(config.bandPresets());
		return stored == null ? BandPresets.DEFAULT : stored;
	}

	/**
	 * Whether a {@code ConfigChanged} key is addendum Z's price presets (Z1) - the fourth road, and the one that
	 * reaches nothing but the panel: it is not a filter field (the chips apply a band, they are not one), not a
	 * figure the service computes, and not one of the card's show/hide switches.
	 */
	static boolean isPresetKey(@Nullable String key) { return BAND_PRESETS_KEY.equals(key); }

	/**
	 * The fifteenth stored key as the shape the header is drawn in (AA1) - the plugin's only reader of
	 * {@code foldOpen}. The panel's {@code Prefs.loadFoldOpen}, the value {@link #startUp()} opens the fold on, and
	 * what {@link #onConfigChanged} hands the panel when the switch is ticked on the settings page.
	 *
	 * <p>A plain {@code boolean}: the seam's {@code Boolean} exists so a {@code Prefs} with nothing stored can say
	 * "nothing stored" and be given the shipped default, and this plugin always has an answer -
	 * {@code ConfigManager} writes the interface's own default over a fresh profile before any of this runs, so
	 * {@code config.foldOpen()} is true there rather than absent.
	 */
	boolean foldOpenFromConfig() { return config.foldOpen(); }

	/**
	 * Whether a {@code ConfigChanged} key is addendum AA's fold switch (AA1) - the fifth road, and the second that
	 * reaches nothing but the panel: it is not a filter field (the fold HOLDS the two bound fields, it is not a
	 * bound), not a figure the service computes, and not one of the card's show/hide switches.
	 */
	static boolean isFoldKey(@Nullable String key) { return FOLD_OPEN_KEY.equals(key); }

	/**
	 * The sixteenth stored key as the tab the sidebar opens on (AU) - the plugin's only reader of {@code startTab}:
	 * the panel's {@code Prefs.loadStartTab}, the value {@link #startUp()} seeds the panel's remembered tab with, and what
	 * {@link #onConfigChanged} hands it when the item changes on the settings page. Never null: a config that answers
	 * none (a mock) reads as {@link SidebarView#ITEMS}.
	 */
	SidebarView startTabFromConfig() {
		SidebarView v = config.startTab();
		return v == null ? SidebarView.ITEMS : v;
	}

	/**
	 * Whether a {@code ConfigChanged} key is addendum AU's start-tab setting - the sixth road, and like the fold's it
	 * reaches nothing but the panel.
	 */
	static boolean isStartTabKey(@Nullable String key) { return START_TAB_KEY.equals(key); }

	/**
	 * The eighteenth stored key as whether the History tab shows the days before 1.0.9 (1.0.9 part 5) - the plugin's
	 * only reader of {@code includeLegacyHistory}: the panel's {@code Prefs.loadIncludeLegacy}, the value
	 * {@link #startUp()} seeds the tab with, and what {@link #onConfigChanged} hands the panel when the key changes
	 * under it. A plain {@code boolean}: the config's own default (false) answers a fresh profile.
	 */
	boolean includeLegacyFromConfig() { return config.includeLegacyHistory(); }

	/**
	 * Whether a {@code ConfigChanged} key is 1.0.9 part 5's "include days before 1.0.9" - a road of its own after the
	 * start tab's, and like the fold's it reaches nothing but the panel. The settings page does not list the item
	 * (it is hidden), so a change here comes from the settings menu's own item or from a hand-edited profile.
	 */
	static boolean isLegacyKey(@Nullable String key) { return INCLUDE_LEGACY_KEY.equals(key); }

	/**
	 * The nineteenth stored key as the colour a rise is drawn in (1.1.0 part B) - the plugin's only reader of
	 * {@code upColour}: the panel's {@code Prefs.loadUpColour}, the value {@link #startUp()} sets the palette with, and what
	 * {@link #onConfigChanged} hands the panel when the key changes. Null only for a config that answers none (a mock),
	 * which the palette and the panel both read as the built-in green.
	 */
	@Nullable
	Color upColourFromConfig() { return config.upColour(); }

	/** The twentieth stored key as the colour a fall is drawn in: {@link #upColourFromConfig}'s twin for {@code downColour}. */
	@Nullable
	Color downColourFromConfig() { return config.downColour(); }

	/**
	 * Whether a {@code ConfigChanged} key is one of 1.1.0 part B's two colours - a road of its own, and like the fold's it
	 * reaches nothing but the panel. Unlike the hidden items above it, the settings page DOES list these two, so a change
	 * here comes from the sidebar's picker or from the page's own.
	 */
	static boolean isColourKey(@Nullable String key) {
		return UP_COLOUR_KEY.equals(key) || DOWN_COLOUR_KEY.equals(key);
	}

	/**
	 * The twenty-fifth stored key as the colour Slot 1 holds for a rise (1.1.0 part J) - the plugin's only reader of
	 * {@code slotUpColour}: the panel's {@code Prefs.loadSlotUpColour} and what {@link #onConfigChanged} hands the panel when
	 * either slot key changes. Null only for a config that answers none (a mock), which the panel reads as Classic's.
	 */
	@Nullable
	Color slotUpFromConfig() { return config.slotUpColour(); }

	/** The twenty-sixth stored key as the colour Slot 1 holds for a fall: {@link #slotUpFromConfig}'s twin. */
	@Nullable
	Color slotDownFromConfig() { return config.slotDownColour(); }

	/**
	 * Whether a {@code ConfigChanged} key is one of 1.1.0 part J's two Slot 1 keys - a road of its own, the colours' twin,
	 * reaching nothing but the panel. Both are hidden from the settings page, so a change here comes from the sidebar's save
	 * row (which the panel's own write guard keeps from echoing) or from a hand-edited profile.
	 */
	static boolean isSlotKey(@Nullable String key) { return SLOT_UP_KEY.equals(key) || SLOT_DOWN_KEY.equals(key); }

	/**
	 * Release 1.2.1's three hidden keys as the one value the sidebar is drawn from - the plugin's only reader of
	 * {@code gpChangeSize}, {@code pctChangeSize} and {@code gpBrightness}: the panel's {@code Prefs.loadChangeText} and what
	 * {@link #onConfigChanged} hands the panel when any of the three changes. A size a config answers none of (a mock) reads as
	 * Normal and a brightness outside 20 to 100 as the default ({@link ChangeText#of}).
	 */
	ChangeText changeTextFromConfig() {
		return ChangeText.of(config.gpChangeSize(), config.pctChangeSize(), config.gpBrightness());
	}

	/**
	 * Whether a {@code ConfigChanged} key is one of release 1.2.1's three change-text keys - a road of its own, the colours'
	 * twin, reaching nothing but the panel. All three are hidden from the settings page, so a change here comes from the List
	 * options menu (which the panel's own write guard keeps from echoing), "Reset to default", or a hand-edited profile.
	 */
	static boolean isChangeTextKey(@Nullable String key) {
		return GP_SIZE_KEY.equals(key) || PCT_SIZE_KEY.equals(key) || GP_BRIGHTNESS_KEY.equals(key);
	}

	/**
	 * Release 1.2.1 part 2's four hidden keys as the Net Worth History tab's own change settings - {@link #changeTextFromConfig}'s
	 * twin, read by the panel's {@code Prefs.loadHistoryText} and by {@link #onConfigChanged}.
	 */
	ChangeText historyTextFromConfig() {
		return ChangeText.of(config.historyGpChangeSize(), config.historyPctChangeSize(), config.historyGpOpacity());
	}

	/**
	 * The range the History chart was left on, or null for "nothing stored" - an empty key, or a stored word that is not one of
	 * the four labels - when the card's window picks it (the panel's {@code Prefs.loadHistoryRange}).
	 */
	@Nullable
	BankHistoryRange historyRangeFromConfig() { return BankHistoryRange.parse(config.historyRange()); }

	/** Whether a {@code ConfigChanged} key is one of part 2's four History keys: the change-text road's passengers, reaching nothing but the panel. */
	static boolean isHistoryKey(@Nullable String key) {
		return HISTORY_GP_SIZE_KEY.equals(key) || HISTORY_PCT_SIZE_KEY.equals(key) || HISTORY_GP_OPACITY_KEY.equals(key)
			|| HISTORY_RANGE_KEY.equals(key);
	}

	/**
	 * The twenty-first stored key as the switch it is (1.1.0 part C): whether the Net Worth History chart is drawn in one
	 * colour - the plugin's only reader of {@code singleChartColour}: the panel's {@code Prefs.loadSingleChartColour} and
	 * what {@link #onConfigChanged} hands the panel when either chart key changes.
	 */
	boolean singleChartFromConfig() { return config.singleChartColour(); }

	/**
	 * The twenty-second stored key as the colour the chart is drawn in while that switch is on: the panel's
	 * {@code Prefs.loadChartColour} and the other half of the road's pair. Null only for a config that answers none (a
	 * mock), which the panel reads as the logo gold.
	 */
	@Nullable
	Color chartColourFromConfig() { return config.chartColour(); }

	/**
	 * Whether a {@code ConfigChanged} key is one of 1.1.0 part C's two chart keys - a road of its own, the colours' twin,
	 * reaching nothing but the panel. The settings page lists both, so a change here comes from the sidebar's menu or
	 * from the page.
	 */
	static boolean isChartKey(@Nullable String key) {
		return SINGLE_CHART_KEY.equals(key) || CHART_COLOUR_KEY.equals(key);
	}

	/**
	 * The twenty-third stored key as the switch it is (1.1.0 part E): whether the sidebar hides every gp amount and item
	 * quantity - the plugin's only reader of {@code hideAmounts}: the panel's {@code Prefs.loadHideAmounts}, the value
	 * {@link #startUp()} seeds the panel with, and what {@link #onConfigChanged} hands the panel when the key changes. A plain
	 * {@code boolean}: the config's own default (false) answers a fresh profile.
	 */
	boolean hideAmountsFromConfig() { return config.hideAmounts(); }

	/**
	 * Whether a {@code ConfigChanged} key is 1.1.0 part E's "hide amounts" - a road of its own, the fold's twin, reaching
	 * nothing but the panel. The settings page lists the item, so a change here comes from the eye or from the page.
	 */
	static boolean isHideKey(@Nullable String key) { return HIDE_AMOUNTS_KEY.equals(key); }

	/**
	 * The twenty-fourth stored key as the switch it is (1.1.0 part G): whether the Items list shows its alch rows - the plugin's
	 * only reader of {@code showAlchRows}: the panel's {@code Prefs.loadShowAlchRows}, the value {@link #startUp()} seeds the
	 * panel with, and what {@link #onConfigChanged} hands the panel when the key changes. A plain {@code boolean}: the config's
	 * own default (false) answers a fresh profile.
	 */
	boolean showAlchFromConfig() { return config.showAlchRows(); }

	/**
	 * Whether a {@code ConfigChanged} key is 1.1.0 part G's "show alch-only items" - a road of its own, the fold's twin, reaching
	 * nothing but the panel. The settings page lists the item, so a change here comes from the menu's tick or from the page.
	 */
	static boolean isAlchKey(@Nullable String key) { return SHOW_ALCH_KEY.equals(key); }

	/**
	 * The panel's and the bridge's way into the config. Writing a widget's value back through
	 * {@link ConfigManager} rather than holding it in the panel is what makes the sidebar and the config panel
	 * one switch: the write posts a {@code ConfigChanged} that {@link #onConfigChanged} turns back into a
	 * filter for whichever half did not make the change.
	 *
	 * <p>{@code gpMin}/{@code gpMax} are stored as {@code int} (a gp band above 2^31 is not a band), so a
	 * filter carrying more is clamped rather than wrapped.
	 *
	 * <p><b>The card's three switches ride the same seam</b> (O2): {@code Prefs.loadHero} / {@code saveHero}
	 * are the panel's way to {@code showBankValue} / {@code showBankMoveGp} / {@code showBankMovePct}, so
	 * ticking one of the hero card's right-click check items writes the config and RuneLite's own settings
	 * panel follows on the {@code ConfigChanged} that write posts - the same round trip the filter widgets have
	 * always made. Both are {@code default} on the interface so a test's throwaway {@code Prefs} need not care;
	 * the plugin MUST override them, or a check item would re-render the card and forget the choice on the next
	 * launch.
	 *
	 * <p><b>And the gear menu's three boxes</b> (Z1): {@code loadPresets} / {@code savePresets} are the way to
	 * {@code bandPresets}, so a preset typed into a box at the foot of the menu is what RuneLite's settings page
	 * then shows on one line, and what the next launch opens the fold with. The save half does LESS than
	 * {@code saveHero} rather than more - one key, no service - because nothing behind the chips is computed.
	 *
	 * <p><b>And the band button itself</b> (AA1): {@code loadFoldOpen} / {@code saveFoldOpen} are the way to
	 * {@code foldOpen}, the same one-key-no-service shape as the pair above, so a fold the reader shut stays shut
	 * across a relaunch and RuneLite's settings page shows the switch unticked. The load half answers a
	 * {@code Boolean} the panel treats as "nothing stored = open"; this implementation never answers null, the
	 * config having a default of its own.
	 *
	 * <p><b>And so do the settings menu's five switches</b> (Q3, T1, Y1, 1.0.9 part 3): {@code loadOptions} /
	 * {@code saveOptions} are the way
	 * to {@code countCash} / {@code countUntradeables} / {@code livePrices} / {@code countInventory} /
	 * {@code countGrandExchange} - a sixth, {@code holdingOnRows}, travelled here until addendum AO deleted it (AO1),
	 * and a seventh, {@code showHoverText}, until release 1.2.0 did.
	 * The save half does one thing more
	 * than {@code saveHero} does, and the comment inside it says why: the switch it wrote is suppressed on the
	 * {@code ConfigChanged} round trip as this thread's own write, and three of the five change figures the
	 * SERVICE owns, so it is told directly.
	 */
	BankPriceMovementPanel.Prefs configPrefs() {
		return new BankPriceMovementPanel.Prefs() {
			@Override
			public RowFilter load() { return filterFromConfig(); }

			@Override
			public void save(RowFilter filter) {
				if (filter == null) { return; }
				// The five writes are ONE change of mind, and each one posts a ConfigChanged on this very
				// thread as it lands. saveColour marks the thread for each write, which keeps onConfigChanged out
				// of the middle of them: see prefsWriter.
				saveColour("gpMin", clampToInt(filter.gpMin()));
				saveColour("gpMax", clampToInt(filter.gpMax()));
				saveColour("sortMode", filter.sort());
				saveColour("sortDescending", filter.descending());
				saveColour("window", filter.window());
			}

			@Override
			public HeroVisibility loadHero() { return heroFromConfig(); }

			@Override
			public void saveHero(HeroVisibility hero) {
				if (hero == null) { return; }
				// The three writes are ONE change of mind, exactly as save's five are, and they are marked for
				// the same reason: each posts a ConfigChanged on this very thread as it lands, and the check
				// item that was ticked has already painted the card itself (setHeroVisibility applies, then
				// calls this). Unmarked, one tick re-rendered the card three more times - twice from a config
				// in which only some of the three keys had been written. See prefsWriter.
				//
				// All three every time: a check item that only wrote its own key would leave the other two
				// unstored the first time a fresh profile touches the menu.
				saveColour(SHOW_VALUE_KEY, hero.value());
				saveColour(SHOW_GP_KEY, hero.gp());
				saveColour(SHOW_PCT_KEY, hero.pct());
			}

			@Override
			public ViewOptions loadOptions() { return optionsFromConfig(); }

			@Override
			public void saveOptions(ViewOptions options) {
				if (options == null) { return; }
				// Five writes since release 1.2.0 (six from 1.0.9 part 3 to 1.1.2), one change of mind, guarded
				// exactly as saveHero's three are: ConfigManager posts a ConfigChanged on this very thread as
				// each key lands, and the check item that was ticked has already applied the switch itself.
				// Unguarded, ticking one item would recompute the whole bank value again for every other key,
				// from a config in which only some of the five had been written - and each of those figures
				// would be wrong on screen for as long as the recompute took.
				//
				// All five every time, for saveHero's reason: an item that wrote only its own key would
				// leave the others unstored the first time a fresh profile touched the menu.
				saveColour(COUNT_CASH_KEY, options.countCash());
				saveColour(COUNT_UNTRADEABLES_KEY, options.countUntradeables());
				// T1, and the one of the five that is worth a fetch: PriceService stops asking for the
				// traded feeds altogether when this goes off, so it must be stored before the service is
				// told below or a relaunch would quietly turn them back on.
				saveColour(LIVE_PRICES_KEY, options.livePrices());
				// Y1. Nothing is fetched for this one - the inventory and the worn gear come from the
				// client, not from the wiki - but it is stored the same way and before the service is
				// told below, or the choice would be forgotten by the next launch.
				saveColour(COUNT_INVENTORY_KEY, options.countInventory());
				// 1.0.9 part 3. The Grand Exchange offers come from the client the same way, and it is stored
				// with the rest before the service is told below.
				saveColour(COUNT_GRAND_EXCHANGE_KEY, options.countGrandExchange());
				// Release 1.2.4: the bonds switch, stored with the rest before the service is told below.
				saveColour(COUNT_BONDS_KEY, options.countBonds());
				// ...and then, whether or not there was a manager to write to, the half the guard just
				// suppressed. The gear's check item paints the card and the rows itself, but the sums
				// behind the bank value are the service's (Q4/Q5), and the ConfigChanged that would have carried
				// them was skipped as this thread's own write. A service that already holds these options does
				// nothing with them, so saying it here as well as on the config round trip cannot double-count.
				PriceService s = service;
				if (s != null) {
					s.setOptions(options);
				}
			}

			@Override
			public BandPresets loadPresets() { return presetsFromConfig(); }

			@Override
			public void savePresets(BandPresets presets) {
				// ONE key, and still guarded (see prefsWriter): ConfigManager posts its ConfigChanged on this very
				// thread as the write lands, and the boxes that made the change have already applied it to the fold
				// themselves (BankPriceMovementPanel.setPresets applies, then calls this). The round trip would
				// therefore relabel four chips that are already right, from the EDT, while the user is still typing
				// in the next box.
				//
				// Nothing else happens here - no setOptions tail as saveOptions has, and no setFilter: the service
				// has never been told what the chips offer, because it decides nothing about them.
				//
				// The stored form is the value's OWN text (Z1): ascending, trimmed, in the shorthand the boxes print, so
				// what the settings page shows and what the three boxes show are the same string. ConfigManager's generic
				// overload turns a String into that same String, so the write is saveColour's like every other key's.
				saveColour(BAND_PRESETS_KEY, presets == null ? null : presets.format());
			}

			@Override
			public Boolean loadFoldOpen() { return foldOpenFromConfig(); }

			@Override
			public void saveFoldOpen(boolean open) {
				// ONE key and no service, exactly as savePresets above (AA1), and guarded for the same reason:
				// ConfigManager posts its ConfigChanged on this very thread as the write lands, and the band
				// button that made the change has already taken the fold out of the header itself
				// (BankPriceMovementPanel.pressFold applies, then calls this). The round trip would re-lay the
				// header a second time for a state it is already in.
				saveColour(FOLD_OPEN_KEY, open);
			}

			// A stored flag with no settings item: nothing to show on the settings page, and nothing to reset.
			@Override
			public boolean chartHintSeen() {
				ConfigManager cm = configManager;
				return cm != null && "true".equals(cm.getConfiguration(BankPriceMovementConfig.GROUP, "chartHintSeen"));
			}

			@Override
			public void saveChartHintSeen() { saveColour("chartHintSeen", true); }

			@Override
			public SidebarIcon sidebarIcon() { return sidebarIconFromConfig(); }

			// Not guarded as the others are: the change this write posts is what swaps the button, as from the settings page.
			@Override
			public void saveSidebarIcon(SidebarIcon icon) {
				ConfigManager cm = configManager;
				if (cm != null) { cm.setConfiguration(BankPriceMovementConfig.GROUP, SIDEBAR_ICON_KEY, icon); }
			}

			@Override
			public Map<Integer, Integer> references() { return storedReferences(); }

			@Override
			public void saveReference(int itemId, int productId) { storeReference(itemId, productId); }

			@Override
			public SidebarView loadStartTab() { return startTabFromConfig(); }

			@Override
			public void saveStartTab(SidebarView tab) {
				// ONE key and no service, guarded as saveFoldOpen is: the toggle has already moved itself, and
				// the ConfigChanged this write posts on this thread would only move it again.
				saveColour(START_TAB_KEY, tab);
			}

			@Override
			public Boolean loadIncludeLegacy() { return includeLegacyFromConfig(); }

			@Override
			public void saveIncludeLegacy(boolean include) {
				// ONE key and no service, guarded as saveFoldOpen is (1.0.9 part 5): the menu item that was ticked has
				// already redrawn the tab itself (BankPriceMovementPanel.pressLegacy applies, then calls this), and the
				// ConfigChanged this write posts on this thread would only draw it a second time.
				saveColour(INCLUDE_LEGACY_KEY, include);
			}

			@Override
			public Color loadUpColour() { return upColourFromConfig(); }

			@Override
			public void saveUpColour(Color colour) { saveColour(UP_COLOUR_KEY, colour); }

			@Override
			public Color loadDownColour() { return downColourFromConfig(); }

			@Override
			public void saveDownColour(Color colour) { saveColour(DOWN_COLOUR_KEY, colour); }

			@Override
			public Color loadSlotUpColour() { return slotUpFromConfig(); }

			@Override
			public void saveSlotUpColour(Color colour) { saveColour(SLOT_UP_KEY, colour); }

			@Override
			public Color loadSlotDownColour() { return slotDownFromConfig(); }

			@Override
			public void saveSlotDownColour(Color colour) { saveColour(SLOT_DOWN_KEY, colour); }

			@Override
			public ChangeText loadChangeText() { return changeTextFromConfig(); }

			@Override
			public void saveChangeText(ChangeText text) {
				// Three keys and no service, guarded like the colours' pair: the menu's bar or box (or "Reset to default") that was
				// pressed has already redrawn the rows itself (BankPriceMovementPanel.pressChangeText applies, then calls this).
				if (text == null) { return; }
				saveColour(GP_SIZE_KEY, text.gp());
				saveColour(PCT_SIZE_KEY, text.pct());
				saveColour(GP_BRIGHTNESS_KEY, text.brightness());
			}

			@Override
			public ChangeText loadHistoryText() { return historyTextFromConfig(); }

			@Override
			public void saveHistoryText(ChangeText text) {
				// The Items pair's twin: three keys and no service, guarded like the colours' pair.
				if (text == null) { return; }
				saveColour(HISTORY_GP_SIZE_KEY, text.gp());
				saveColour(HISTORY_PCT_SIZE_KEY, text.pct());
				saveColour(HISTORY_GP_OPACITY_KEY, text.brightness());
			}

			@Override
			public BankHistoryRange loadHistoryRange() { return historyRangeFromConfig(); }

			@Override
			public void saveHistoryRange(BankHistoryRange range) {
				// One key and no service, guarded like the rest: the chart is already on the range, and the label is what is stored.
				saveColour(HISTORY_RANGE_KEY, range == null ? null : range.label());
			}

			@Override
			public Boolean loadSingleChartColour() { return singleChartFromConfig(); }

			@Override
			public void saveSingleChartColour(boolean single) { saveColour(SINGLE_CHART_KEY, single); }

			@Override
			public Color loadChartColour() { return chartColourFromConfig(); }

			@Override
			public void saveChartColour(Color colour) { saveColour(CHART_COLOUR_KEY, colour); }

			@Override
			public Boolean loadHideAmounts() { return hideAmountsFromConfig(); }

			@Override
			public void saveHideAmounts(boolean hide) {
				// One key and no service, guarded like the colour switches: the eye that was pressed has already redrawn the
				// sidebar itself (BankPriceMovementPanel.pressHideAmounts applies, then calls this).
				saveColour(HIDE_AMOUNTS_KEY, hide);
			}

			@Override
			public Boolean loadShowAlchRows() { return showAlchFromConfig(); }

			@Override
			public void saveShowAlchRows(boolean show) {
				// One key and no service, guarded like the eye's: the tick that was pressed has already redrawn the list itself
				// (BankPriceMovementPanel.pressShowAlchRows applies, then calls this).
				saveColour(SHOW_ALCH_KEY, show);
			}
		};
	}

	/**
	 * ONE key and no service, written with the thread marked as {@link #prefsWriter} (1.1.0 parts B and C; every other
	 * save in {@link #configPrefs()} goes through it since release 1.2.2): the picker, the menu item
	 * or the Reset button that made the change has already drawn the sidebar in it itself (the panel applies, then calls
	 * this), and the {@code ConfigChanged} this write posts on this thread would only draw it a second time. A null value or
	 * no manager writes nothing. Restored rather than nulled, so a nested write (there is none today) still ends with the
	 * outer one's mark in place.
	 */
	private void saveColour(String key, @Nullable Object value) {
		ConfigManager cm = configManager;
		if (value == null || cm == null) { return; }
		Thread outer = prefsWriter;
		prefsWriter = Thread.currentThread();
		try {
			cm.setConfiguration(BankPriceMovementConfig.GROUP, key, value);
		} finally {
			prefsWriter = outer;
		}
	}

	private static final String SIDEBAR_ICON_KEY = "sidebarIcon";

	/** A stored setting of RuneLite's own per account, with no settings item (1.4.0). */
	private static final String REFERENCES_KEY = "references";

	private Map<Integer, Integer> storedReferences() {
		ConfigManager cm = configManager;
		if (cm == null || !BankSnapshot.isAccount(accountHash)) { return new TreeMap<>(); }
		return ReferencePrices.shipped().parse(cm.getRSProfileConfiguration(BankPriceMovementConfig.GROUP, REFERENCES_KEY));
	}

	private void storeReference(int itemId, int productId) {
		ConfigManager cm = configManager;
		if (cm == null || !BankSnapshot.isAccount(accountHash)) { return; }
		Map<Integer, Integer> picks = storedReferences();
		if (productId > 0) {
			picks.put(itemId, productId);
		} else {
			picks.remove(itemId);
		}
		Thread outer = prefsWriter;
		prefsWriter = Thread.currentThread();
		try {
			if (picks.isEmpty()) {
				cm.unsetRSProfileConfiguration(BankPriceMovementConfig.GROUP, REFERENCES_KEY);
			} else {
				cm.setRSProfileConfiguration(BankPriceMovementConfig.GROUP, REFERENCES_KEY, ReferencePrices.format(picks));
			}
		} finally {
			prefsWriter = outer;
		}
		PriceService s = service;
		if (s != null) {
			s.setReferences(picks);
		}
	}

	/** RuneLite has moved to another account's settings: its picks are read again. At a logout it moves to none: they stand. */
	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event) {
		PriceService s = service;
		if (s != null && sentLoggedIn && event.getNewProfile() != null) {
			s.setReferences(storedReferences());
		}
	}

	private static Integer clampToInt(long gp) {
		if (gp <= 0) { return 0; }
		return (int) Math.min(gp, Integer.MAX_VALUE);
	}

	// ---------------------------------------------------------------- account identity

	/**
	 * CLIENT THREAD. Reads and caches the logged-in account's hash and RuneScape profile type, and answers the
	 * hash. {@code Client.getAccountHash()} comes from {@code com.jagex.oldscape.pub.OAuthApi} (clone
	 * OAuthApi.java:32) and {@code RuneScapeProfileType.getCurrent(client)} (clone RuneScapeProfileType.java:60)
	 * never answers null, so the pair {@link PriceStore} keys its files on is always well formed.
	 */
	private long rememberAccount() {
		long hash = client.getAccountHash();
		accountHash = hash;
		profileType = RuneScapeProfileType.getCurrent(client).name();
		return hash;
	}
}
