package com.bankpricemovement;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 1.4.0, "Get reference price from": a picked product less its ingredients prices a listed untradeable. The fixture is
 * {@link PriceServiceTest}'s own bank (6,290,824 gp) with ten Crystal shards put in it.
 */
public class ReferencePickTest
{
	private static final long BANK_VALUE = 6_290_824L;
	private static final int SHARD = 23962;
	private static final int PRODUCT = 23685;
	private static final int INGREDIENT = 12695;
	private static final int GREEN_HAT = 658;
	/** 20,000 x 5/2 - 10,000 x 5/2. */
	private static final long UNIT = 25_000L;

	private final PriceServiceTest f = new PriceServiceTest();

	@Before
	public void setUp()
	{
		f.setUp();
		// The wiki names the two potions after two fixture items, so the recorded tables give them a "then".
		final PriceStore.Stamped<Map<Integer, String>> stored = f.store.loadMapping();
		final Map<Integer, String> names = new HashMap<>(stored.value());
		names.put(PRODUCT, "Item 1");
		names.put(INGREDIENT, "Green hat");
		when(f.store.loadMapping()).thenReturn(new PriceStore.Stamped<>(names, stored.fetchedAtMillis()));
		price(PRODUCT, 20_000L);
		price(INGREDIENT, 10_000L);
	}

	private void price(final int id, final long gp)
	{
		when(f.itemManager.getItemPriceWithSource(eq(id), eq(false))).thenReturn(gp);
	}

	private static BankSnapshot withShards(final long account)
	{
		final BankSnapshot snapshot = PriceServiceTest.bank(PriceServiceTest.T0, account);
		snapshot.items.add(new BankItem(SHARD, 10, "Crystal shard", true, true, 6_000));
		return snapshot;
	}

	private void warmUp()
	{
		f.warmUpWith(withShards(PriceServiceTest.ACCOUNT));
	}

	private void pick(final int product)
	{
		f.service.setReferences(Collections.singletonMap(SHARD, product));
	}

	private MovementRow shard()
	{
		return PriceServiceTest.rowFor(f.lastRows(), SHARD);
	}

	@Test
	public void nothingPickedIsAsItWas()
	{
		warmUp();
		assertEquals(MovementRow.PriceSource.ALCH, shard().source());
		assertEquals(BANK_VALUE, f.lastStatus().portfolio().valueNow());
		f.service.setReferences(Collections.<Integer, Integer>emptyMap());
		f.service.setReferences(Collections.singletonMap(SHARD, 4151));
		assertEquals("an unknown pair is ignored", MovementRow.PriceSource.ALCH, shard().source());
		assertEquals(BANK_VALUE, f.lastStatus().portfolio().valueNow());
	}

	@Test
	public void aPickedPriceIsTheProductLessTheIngredientAndMovesWithBoth()
	{
		warmUp();
		pick(PRODUCT);

		final MovementRow row = shard();
		assertEquals(MovementRow.PriceSource.PARTS, row.source());
		assertEquals(Long.valueOf(UNIT), row.unitPrice());
		assertEquals("counted with Include alch-only untradeables off", BANK_VALUE + 10 * UNIT,
			f.lastStatus().portfolio().valueNow());
		assertEquals(f.lastStatus().bankItems(), f.lastStatus().portfolio().itemsTotal());

		final long productThen = PriceServiceTest.rowFor(f.lastRows(), PriceServiceTest.item(1)).thenPrice();
		final long ingredientThen = PriceServiceTest.rowFor(f.lastRows(), GREEN_HAT).thenPrice();
		final long then = productThen * 5 / 2 - ingredientThen * 5 / 2;
		assertTrue(then > 0L);
		assertEquals(Long.valueOf(then), row.thenPrice());
		assertEquals(Long.valueOf(UNIT - then), row.deltaGp());

		pick(0);
		assertEquals("back to High alch", MovementRow.PriceSource.ALCH, shard().source());
		assertEquals(BANK_VALUE, f.lastStatus().portfolio().valueNow());
	}

	@Test
	public void aMissingIngredientPriceOrASumOfNothingFallsBackToAlch()
	{
		price(INGREDIENT, 0L);
		warmUp();
		pick(PRODUCT);
		assertEquals(MovementRow.PriceSource.ALCH, shard().source());
		assertEquals(BANK_VALUE, f.lastStatus().portfolio().valueNow());
		assertNull(f.lastStatus().references().get(SHARD)[0]);

		price(INGREDIENT, 20_000L);
		f.service.setBank(withShards(PriceServiceTest.ACCOUNT));
		f.service.setOptions(ViewOptions.DEFAULT.withCountUntradeables(true));
		assertEquals("product less ingredient is nothing", MovementRow.PriceSource.ALCH, shard().source());
	}

	@Test
	public void theStatusNamesEveryOptionsPriceAndThePickedOneIsTheRows()
	{
		warmUp();
		Long[] prices = f.lastStatus().references().get(SHARD);
		assertEquals(ReferencePrices.shipped().options(SHARD).size(), prices.length);
		assertEquals("unpicked, the price a pick would give", Long.valueOf(UNIT), prices[0]);
		assertNull("an option nothing prices", prices[1]);

		pick(PRODUCT);
		prices = f.lastStatus().references().get(SHARD);
		assertEquals(shard().unitPrice(), prices[0]);
		assertEquals(1, f.lastStatus().references().size());
	}

	@Test
	public void nothingListedHeldMeansNoExtraLookup()
	{
		f.warmUpWith(PriceServiceTest.bank(PriceServiceTest.T0));
		assertTrue(f.lastStatus().references().isEmpty());
		verify(f.itemManager, never()).getItemPriceWithSource(eq(PRODUCT), eq(false));
		verify(f.itemManager, never()).getItemPriceWithSource(eq(INGREDIENT), eq(false));
	}

	@Test
	public void oneAccountsPickNeverPricesAnother()
	{
		final long other = 77L;
		when(f.store.loadBank(anyLong(), anyString())).thenReturn(BankSnapshot.EMPTY);
		when(f.store.loadBank(eq(other), anyString())).thenReturn(withShards(other));
		warmUp();
		pick(PRODUCT);
		assertEquals(MovementRow.PriceSource.PARTS, shard().source());

		f.service.setLoggedIn(false, 0L, "");
		assertEquals("logged out, the drawn bank keeps its own", MovementRow.PriceSource.PARTS, shard().source());
		f.service.setLoggedIn(true, other, PriceServiceTest.PROFILE);
		assertNotEquals(MovementRow.PriceSource.PARTS, shard().source());
		assertEquals(BANK_VALUE, f.lastStatus().portfolio().valueNow());
	}

	@Test
	public void anIngredientIsTakenOffTheGradedFigureToo()
	{
		final BankItem.Part product = new BankItem.Part(1, 5, "");
		final BankItem.Part ingredient = new BankItem.Part(2, -5, "");
		product.per = 2;
		ingredient.per = 2;
		final Map<Integer, GradedMove> moves = new HashMap<>();
		moves.put(1, figure(1_000L, 200L));
		moves.put(2, figure(600L, 100L));

		final GradedMove sum = GradeMath.combineParts(Arrays.asList(product, ingredient), moves::get);
		assertEquals(Long.valueOf(1_000L), sum.thenMark());
		assertEquals(Long.valueOf(1_250L), sum.price());

		moves.put(2, figure(600L, 700L));
		final GradedMove none = GradeMath.combineParts(Arrays.asList(product, ingredient), moves::get);
		assertNull("a sum of 0 or less is no figure", none.price());
		assertEquals("both parts traded, so it never says no trades", "", none.word());
		assertEquals("", MovementRowPanel.provenance(none, MovementWindow.D1, false));
		assertEquals("", MovementRowPanel.provenance(none, MovementWindow.D30, false));
	}

	/**
	 * Live, the plain potion sells for more than the finished one while the guide prices still say otherwise: the pick is worth
	 * nothing right now, so the shards are at their alch value - not at the guide's higher figure - and the list shows no price.
	 */
	@Test
	public void aPickWorthNothingLiveIsAlchAndNotTheGuidesFigure()
	{
		final long now = f.clock.get() / 1000L;
		final Map<Integer, TradedPriceClient.Quote> quotes = new HashMap<>();
		quotes.put(PRODUCT, new TradedPriceClient.Quote(9_000L, now - 3_600L, 9_000L, now - 7_200L));
		quotes.put(INGREDIENT, new TradedPriceClient.Quote(9_500L, now - 3_600L, 9_500L, now - 7_200L));
		f.warmUpLiveWith(withShards(PriceServiceTest.ACCOUNT), quotes);
		pick(PRODUCT);
		assertEquals("the guide prices alone make it worth something", MovementRow.PriceSource.PARTS, shard().source());

		final Map<Integer, TradedPriceClient.Bucket> yesterday = new HashMap<>(PriceServiceTest.tradedSep7());
		yesterday.put(PRODUCT, new TradedPriceClient.Bucket(9_000L, 500L, 9_000L, 500L));
		yesterday.put(INGREDIENT, new TradedPriceClient.Bucket(9_500L, 500L, 9_500L, 500L));
		f.answerDay(PriceServiceTest.SEP_7, yesterday);

		assertEquals(MovementRow.PriceSource.ALCH, shard().source());
		assertEquals(Long.valueOf(6_000L), shard().unitPrice());
		assertNull(f.lastStatus().references().get(SHARD)[0]);
	}

	private static GradedMove figure(final long then, final long delta)
	{
		return new GradedMove(Grade.SOLID, GradeWords.SOLID, delta / (double) then, then, delta, false, null, null, null,
			null, null);
	}
}
