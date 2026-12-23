package com.bankpricemovement;

import java.util.Arrays;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

/**
 * One item's price over time (release 1.3.0): unix seconds and gp, oldest first, never changed once made. A point's price is
 * the middle of the wiki's average high and low price, or the one of them that is there.
 */
final class PriceSeries {
	final long[] t;
	final long[] p;
	/** How many traded in each point's step. */
	final long[] v;

	PriceSeries(long[] t, long[] p) { this(t, p, new long[t.length]); }

	PriceSeries(long[] t, long[] p, long[] v) {
		this.t = t;
		this.p = p;
		this.v = v;
	}

	int size() { return t.length; }

	long first() { return p[0]; }

	long last() { return p[p.length - 1]; }

	long low() { return Arrays.stream(p).min().orElse(0L); }

	long high() { return Arrays.stream(p).max().orElse(0L); }

	/** The points in the window of {@code days} days ending at {@code end}. */
	PriceSeries cut(long end, int days) {
		int from = 0;
		int to = t.length;
		while (from < to && t[from] < end - days * 86_400L) {
			from++;
		}
		while (to > from && t[to - 1] > end) {
			to--;
		}
		return new PriceSeries(Arrays.copyOfRange(t, from, to), Arrays.copyOfRange(p, from, to), Arrays.copyOfRange(v, from, to));
	}

	/** Every price times {@code num / den}: a part's count per item, the bond's nine tenths. */
	PriceSeries scaled(long num, long den) {
		return new PriceSeries(t, Arrays.stream(p).map(x -> x * num / den).toArray(), v);
	}

	/**
	 * This series plus {@code other}, over the times of both: each keeps its last price until its next, and the sum starts
	 * at the first time both have one. It carries no traded count (-1): one count across two items means nothing.
	 */
	PriceSeries plus(PriceSeries other) {
		long[] times = LongStream.concat(Arrays.stream(t), Arrays.stream(other.t)).sorted().distinct().toArray();
		long[] sum = new long[times.length];
		int n = 0;
		int i = -1;
		int j = -1;
		for (long time : times) {
			while (i + 1 < t.length && t[i + 1] <= time) {
				i++;
			}
			while (j + 1 < other.t.length && other.t[j + 1] <= time) {
				j++;
			}
			if (i >= 0 && j >= 0) {
				times[n] = time;
				sum[n++] = p[i] + other.p[j];
			}
		}
		long[] none = new long[n];
		Arrays.fill(none, -1L);
		return new PriceSeries(Arrays.copyOf(times, n), Arrays.copyOf(sum, n), none);
	}

	/** The points whose price is above nothing; this series itself when they all are. */
	PriceSeries positive() {
		int[] keep = IntStream.range(0, t.length).filter(i -> p[i] > 0L).toArray();
		if (keep.length == t.length) { return this; }
		return new PriceSeries(Arrays.stream(keep).mapToLong(i -> t[i]).toArray(),
			Arrays.stream(keep).mapToLong(i -> p[i]).toArray(), Arrays.stream(keep).mapToLong(i -> v[i]).toArray());
	}

	/** The index of the point nearest in time to {@code seconds}. */
	int nearest(long seconds) {
		int best = 0;
		for (int i = 1; i < t.length; i++) {
			if (Math.abs(t[i] - seconds) < Math.abs(t[best] - seconds)) { best = i; }
		}
		return best;
	}

	/** Where the last price sits between the low and the high, 0 to 1 (a half when they are the same). */
	double marker() { return high() == low() ? 0.5 : (double) (last() - low()) / (high() - low()); }
}
