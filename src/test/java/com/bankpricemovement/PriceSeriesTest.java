package com.bankpricemovement;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

/** The chart's series maths (release 1.3.0): the range cut, the change, the low and high, the marker, the scaling. */
public class PriceSeriesTest
{
	private static final long DAY = 86_400L;

	/** Points every 12 hours over 3 days: prices 100, 110, 120, ... */
	private static PriceSeries three()
	{
		final long[] t = new long[7];
		final long[] p = new long[7];
		for (int i = 0; i < 7; i++)
		{
			t[i] = 1_000_000L + i * DAY / 2;
			p[i] = 100L + 10L * i;
		}
		return new PriceSeries(t, p);
	}

	@Test
	public void theCutKeepsTheDaysBeforeTheLastPointAndTheLastPoint()
	{
		final PriceSeries one = three().cut(three().t[6], 1);
		assertEquals(3, one.size());
		assertEquals(140L, one.first());
		assertEquals(160L, one.last());
		assertEquals("a range longer than the series keeps it all", 7, three().cut(three().t[6], 30).size());
		assertEquals("a window ending after the last point holds only what falls in it", 1, three().cut(three().t[6] + DAY, 1).size());
		assertEquals("a window ending long after it holds nothing", 0, three().cut(three().t[6] + 5 * DAY, 1).size());
	}

	@Test
	public void theChangeIsTheLastPointAgainstTheFirstOfTheCutRange()
	{
		final PriceSeries cut = three().cut(three().t[6], 1);
		assertEquals(20L, cut.last() - cut.first());
	}

	@Test
	public void lowAndHighAreTheExtremesNotTheEnds()
	{
		final PriceSeries s = new PriceSeries(new long[]{1, 2, 3, 4}, new long[]{50, 90, 20, 60});
		assertEquals(20L, s.low());
		assertEquals(90L, s.high());
	}

	@Test
	public void theMarkerSitsWhereTheLastPriceIsBetweenLowAndHigh()
	{
		assertEquals(0.5, new PriceSeries(new long[]{1, 2, 3}, new long[]{0, 100, 50}).marker(), 1e-9);
		assertEquals(1.0, three().marker(), 1e-9);
		assertEquals("a flat series has its marker in the middle", 0.5,
			new PriceSeries(new long[]{1, 2}, new long[]{7, 7}).marker(), 1e-9);
	}

	@Test
	public void scalingMultipliesEveryPriceByNumOverDen()
	{
		final PriceSeries s = new PriceSeries(new long[]{1, 2}, new long[]{100, 200});
		assertEquals(600L, s.scaled(3, 1).last());
		assertEquals("the bond's nine tenths", 180L, s.scaled(9, 10).last());
	}

	@Test
	public void theNearestPointIsTheOneClosestInTime()
	{
		final PriceSeries s = three();
		assertEquals(0, s.nearest(0));
		assertEquals(2, s.nearest(s.t[2] + 100));
		assertEquals(6, s.nearest(Long.MAX_VALUE / 2));
	}

	@Test
	public void twoSeriesAddUpOverBothTimesEachKeepingItsLastPrice()
	{
		final PriceSeries a = new PriceSeries(new long[]{10, 20, 40}, new long[]{100, 110, 130});
		final PriceSeries b = new PriceSeries(new long[]{15, 40, 50}, new long[]{1_000, 2_000, 3_000});
		final PriceSeries sum = a.plus(b);
		assertEquals("it starts where both have a price", 15L, sum.t[0]);
		assertEquals(4, sum.size());
		assertEquals(1_100L, sum.p[0]);
		assertEquals("b holds 1,000 while a moves", 1_110L, sum.p[1]);
		assertEquals(20L, sum.t[1]);
		assertEquals("both move at 40", 2_130L, sum.p[2]);
		assertEquals("a holds 130 while b moves", 3_130L, sum.p[3]);
		assertEquals("no traded count for a sum", -1L, sum.v[0]);
		assertEquals("the same either way round", 3_130L, b.plus(a).p[3]);
		assertEquals("nothing in common yet: nothing to draw", 0,
			new PriceSeries(new long[0], new long[0]).plus(a).size());
	}
}
