package com.bankpricemovement;

import com.google.gson.Gson;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import okhttp3.OkHttpClient;
import org.slf4j.LoggerFactory;

/**
 * The OSRS wiki's price history of ONE item, asked for by a click (release 1.3.0): {@code /timeseries?timestep=<step>&id=<id>}
 * through {@link WikiCalls}, the plugin's one request path. Only an open Items row asks, and the "Use live prices" switch
 * does not gate it. Answers are kept in memory by item and step: reused for ten minutes, at most 64 (the oldest out). A
 * failure is not kept, but the same item and step is not asked again for 30 seconds.
 * A kept answer reaches the asker at once on its own thread, a fetched one through {@code swing}. A second asker of a key already in flight joins that request. It also holds the range the
 * player last picked on each item's chart, which a rebuilt row reads back.
 */
final class PriceHistoryClient {
	static final String URL = "https://prices.runescape.wiki/api/v1/osrs/timeseries";
	static final long KEEP_MILLIS = 600_000L;
	static final long RETRY_MILLIS = 30_000L;
	static final int MAX_SERIES = 64;

	final Map<Integer, PriceHistoryRange> picked = new ConcurrentHashMap<>();
	private final Gson gson;
	private final WikiCalls calls;
	private final LongSupplier clock;
	private final Executor swing;
	/** Oldest first; a key in {@link #at} and not here is a failure. */
	private final Map<String, PriceSeries> kept = new LinkedHashMap<>();
	private final Map<String, Long> at = new HashMap<>();
	private final Map<String, List<Consumer<PriceSeries>>> waiting = new HashMap<>();

	PriceHistoryClient(OkHttpClient client, Gson gson, LongSupplier clock, Executor swing) {
		this.gson = gson;
		this.clock = clock;
		this.swing = swing;
		calls = new WikiCalls(LoggerFactory.getLogger(PriceHistoryClient.class), client, gson, "price-history", "off", "",
			body -> null);
	}

	/** The item's whole series at {@code step}, or null when it could not be had; call it from the Swing thread. */
	void load(int id, String step, Consumer<PriceSeries> done) {
		String key = id + "/" + step;
		PriceSeries hit;
		boolean refused;
		synchronized (this) {
			List<Consumer<PriceSeries>> joined = waiting.get(key);
			if (joined != null) {
				joined.add(done);
				return;
			}
			Long when = at.get(key);
			long age = when == null ? KEEP_MILLIS : clock.getAsLong() - when;
			hit = age < KEEP_MILLIS ? kept.get(key) : null;
			refused = hit == null && age < RETRY_MILLIS;
			if (hit == null && !refused) { waiting.put(key, new ArrayList<>(Collections.singletonList(done))); }
		}
		if (hit != null || refused) {
			done.accept(hit);
			return;
		}
		calls.request(URL + "?timestep=" + step + "&id=" + id, this::parse).whenComplete((series, error) ->
			swing.execute(() -> {
				PriceSeries answer = error == null ? series : null;
				List<Consumer<PriceSeries>> askers;
				synchronized (this) {
					askers = waiting.remove(key);
					at.put(key, clock.getAsLong());
					kept.remove(key);
					if (answer != null) { kept.put(key, answer); }
					while (kept.size() > MAX_SERIES) {
						String oldest = kept.keySet().iterator().next();
						kept.remove(oldest);
						at.remove(oldest);
					}
				}
				if (askers != null) { askers.forEach(asker -> asker.accept(answer)); }
			}));
	}

	/** Cancels what is in flight and forgets everything. */
	void stop() {
		calls.cancelInFlight();
		synchronized (this) {
			kept.clear();
			at.clear();
			waiting.clear();
		}
	}

	/** The client's clock in unix seconds. */
	long seconds() { return clock.getAsLong() / 1000L; }

	/** The wiki's body, {@code {"data":[{"timestamp":..,"avgHighPrice":..,"avgLowPrice":..}]}}, as a series. */
	PriceSeries parse(String body) throws WikiPriceException {
		Body parsed = gson.fromJson(body, Body.class);
		if (parsed == null || parsed.data == null) { throw new WikiPriceException("the price history had no data"); }
		long[] t = new long[parsed.data.size()];
		long[] p = new long[t.length];
		long[] v = new long[t.length];
		int n = 0;
		for (Point point : parsed.data) {
			if (point == null || (point.avgHighPrice == null && point.avgLowPrice == null)) { continue; }
			t[n] = point.timestamp;
			v[n] = point.highPriceVolume + point.lowPriceVolume;
			p[n++] = point.avgHighPrice == null ? point.avgLowPrice : point.avgLowPrice == null ? point.avgHighPrice
				: (point.avgHighPrice + point.avgLowPrice) / 2L;
		}
		return new PriceSeries(Arrays.copyOf(t, n), Arrays.copyOf(p, n), Arrays.copyOf(v, n));
	}

	private static final class Body {
		List<Point> data;
	}

	private static final class Point {
		long timestamp;
		Long avgHighPrice;
		long highPriceVolume;
		long lowPriceVolume;
		Long avgLowPrice;
	}
}
