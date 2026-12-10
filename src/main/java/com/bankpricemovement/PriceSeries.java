package com.bankpricemovement;

import java.util.Arrays;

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
