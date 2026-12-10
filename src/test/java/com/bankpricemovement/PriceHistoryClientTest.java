package com.bankpricemovement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.google.gson.Gson;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Before;
import org.junit.Test;

/** {@link PriceHistoryClient} (release 1.3.0): the URL, the parse, and the memory - headless, no socket. */
public class PriceHistoryClientTest
{
	private FakeWiki wiki;
	private AtomicLong now;
	private PriceHistoryClient client;

	@Before
	public void setUp()
	{
		wiki = new FakeWiki();
		now = new AtomicLong(1_000_000L);
		client = new PriceHistoryClient(wiki.client(), new Gson(), now::get, Runnable::run);
	}

	private PriceSeries ask(int id, String step)
	{
		final AtomicReference<PriceSeries> got = new AtomicReference<>();
		final AtomicLong calls = new AtomicLong();
		client.load(id, step, s ->
		{
			got.set(s);
			calls.incrementAndGet();
		});
		assertEquals("answered exactly once", 1L, calls.get());
		return got.get();
	}

	@Test
	public void theUrlNamesTheStepAndTheItem()
	{
		for (PriceHistoryRange range : PriceHistoryRange.values())
		{
			wiki.urls.clear();
			ask(4151 + range.ordinal(), range.step);
			assertEquals("https://prices.runescape.wiki/api/v1/osrs/timeseries?timestep=" + range.step + "&id="
				+ (4151 + range.ordinal()), wiki.urls.get(0));
		}
		assertEquals("1h", PriceHistoryRange.D1.step);
		assertEquals("1h", PriceHistoryRange.D7.step);
		assertEquals("6h", PriceHistoryRange.D30.step);
		assertEquals("6h", PriceHistoryRange.D90.step);
		assertEquals("24h", PriceHistoryRange.D180.step);
	}

	@Test
	public void aPointIsTheMiddleOfBothPricesOrTheOneThatIsThere() throws Exception
	{
		final PriceSeries s = client.parse("{\"data\":["
			+ "{\"timestamp\":10,\"avgHighPrice\":100,\"avgLowPrice\":90},"
			+ "{\"timestamp\":20,\"avgHighPrice\":120,\"avgLowPrice\":null},"
			+ "{\"timestamp\":30,\"avgHighPrice\":null,\"avgLowPrice\":80},"
			+ "{\"timestamp\":40,\"avgHighPrice\":null,\"avgLowPrice\":null}]}");
		assertEquals("the point with neither is left out", 3, s.size());
		assertEquals(95L, s.p[0]);
		assertEquals(120L, s.p[1]);
		assertEquals(80L, s.p[2]);
		assertEquals(30L, s.t[2]);
	}

	@Test
	public void aPointCarriesHowManyTradedInItsStep() throws Exception
	{
		final PriceSeries s = client.parse("{\"data\":["
			+ "{\"timestamp\":10,\"avgHighPrice\":100,\"avgLowPrice\":90,\"highPriceVolume\":130,\"lowPriceVolume\":96},"
			+ "{\"timestamp\":20,\"avgHighPrice\":120,\"avgLowPrice\":null,\"highPriceVolume\":7},"
			+ "{\"timestamp\":30,\"avgHighPrice\":110,\"avgLowPrice\":100}]}");
		assertEquals(226L, s.v[0]);
		assertEquals("one side alone", 7L, s.v[1]);
		assertEquals("no count given", 0L, s.v[2]);
		assertEquals("the count stays with its point through a cut and a scaling", 7L, s.cut(20L, 1).scaled(9L, 10L).v[1]);
	}

	@Test
	public void anEmptyListIsASeriesOfNoPointsAndAMalformedBodyIsAFailure() throws Exception
	{
		assertEquals(0, client.parse("{\"data\":[]}").size());
		wiki.body = url -> "not json {";
		assertNull(ask(1, "1h"));
		wiki.body = url -> "{\"nodata\":1}";
		now.addAndGet(PriceHistoryClient.RETRY_MILLIS);
		assertNull(ask(1, "1h"));
	}

	@Test
	public void aSeriesIsReusedForTenMinutesThenAskedAgain()
	{
		assertNotNull(ask(7, "6h"));
		now.addAndGet(PriceHistoryClient.KEEP_MILLIS - 1L);
		assertNotNull(ask(7, "6h"));
		assertEquals(1, wiki.urls.size());
		now.addAndGet(1L);
		assertNotNull(ask(7, "6h"));
		assertEquals("a new request after ten minutes", 2, wiki.urls.size());
		ask(7, "24h");
		assertEquals("another step is another series", 3, wiki.urls.size());
	}

	@Test
	public void atMostSixtyFourSeriesAreKeptTheOldestOut()
	{
		for (int id = 1; id <= PriceHistoryClient.MAX_SERIES + 1; id++)
		{
			ask(id, "1h");
		}
		assertEquals(PriceHistoryClient.MAX_SERIES + 1, wiki.urls.size());
		ask(2, "1h");
		assertEquals("the newest are still there", PriceHistoryClient.MAX_SERIES + 1, wiki.urls.size());
		ask(1, "1h");
		assertEquals("the oldest went out", PriceHistoryClient.MAX_SERIES + 2, wiki.urls.size());
	}

	@Test
	public void aFailureIsNotKeptButTheSameKeyWaitsThirtySeconds()
	{
		wiki.body = url -> null;
		assertNull(ask(9, "1h"));
		assertNull(ask(9, "1h"));
		assertEquals("not asked again inside 30 seconds", 1, wiki.urls.size());
		assertNull("another item is asked at once", ask(10, "1h"));
		assertEquals(2, wiki.urls.size());
		now.addAndGet(PriceHistoryClient.RETRY_MILLIS);
		wiki.body = url -> FakeWiki.series(1_700_000_000L, 5, 100L);
		assertNotNull(ask(9, "1h"));
		assertEquals("asked again after 30 seconds, and the answer is kept", 3, wiki.urls.size());
		assertNotNull(ask(9, "1h"));
		assertEquals(3, wiki.urls.size());
	}

	@Test
	public void stopForgetsEverything()
	{
		ask(5, "1h");
		client.stop();
		ask(5, "1h");
		assertEquals(2, wiki.urls.size());
		assertTrue(client.picked.isEmpty());
	}

	@Test
	public void aSecondAskerOfAKeyInFlightJoinsTheFirstRequest()
	{
		wiki.deferred = true;
		final AtomicReference<PriceSeries> first = new AtomicReference<>();
		final AtomicReference<PriceSeries> second = new AtomicReference<>();
		client.load(3, "1h", first::set);
		client.load(3, "1h", second::set);
		assertEquals("one request on the wire", 1, wiki.urls.size());
		wiki.flush();
		assertNotNull(first.get());
		assertTrue("the same answer", first.get() == second.get());
		client.load(4, "1h", s ->
		{
		});
		assertEquals("another key is its own request", 2, wiki.urls.size());
	}
}
