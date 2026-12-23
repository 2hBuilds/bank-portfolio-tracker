package com.bankpricemovement;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** The shipped reference-price list (1.4.0) and the stored form of the picks. */
public class ReferencePricesTest
{
	private static final int[] IDS = {
		23962, 23964, 28285, 28287, 28281, 28291, 28283, 28289, 28279, 28293, 31109, 24217, 28947, 28951, 27627, 11794,
		11800, 11796, 24704, 13446, 28599, 28597, 28595, 28593, 1526, 7980, 32083, 32085, 34068, 34070, 34072, 34074, 13339, 30846, 30640};

	@Test
	public void theShippedFileParsesWhole()
	{
		final ReferencePrices list = ReferencePrices.shipped();
		assertEquals(35, new HashSet<>(boxed()).size());
		int options = 0;
		for (final int id : IDS)
		{
			final Set<Integer> products = new HashSet<>();
			assertTrue("listed: " + id, !list.options(id).isEmpty());
			for (final ReferencePrices.Option option : list.options(id))
			{
				options++;
				assertTrue("a product once per item: " + id, products.add(option.productId));
				final List<BankItem.Part> parts = option.parts;
				assertTrue(parts.size() <= 4);
				assertEquals(option.productId, parts.get(0).id);
				assertTrue("the product is added", parts.get(0).quantity > 0L);
				for (int i = 1; i < parts.size(); i++)
				{
					assertTrue("an ingredient is taken off", parts.get(i).quantity < 0L);
					assertTrue(parts.get(i).id > 0);
				}
				for (final BankItem.Part part : parts)
				{
					assertTrue(part.per >= 1L);
				}
			}
		}
		assertEquals(76, options);
		assertTrue(list.options(995).isEmpty());
	}

	private static List<Integer> boxed()
	{
		final Integer[] out = new Integer[IDS.length];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = IDS[i];
		}
		return Arrays.asList(out);
	}

	@Test
	public void aBadLineIsSkippedAndTheRestStand()
	{
		final ReferencePrices list = ReferencePrices.of(Arrays.asList("# note", "junk", "1|x|w|2*1/1", "1|0|w|2*1/1"));
		assertEquals(1, list.options(1).size());
		assertNotNull(list.find(1, 2));
	}

	@Test
	public void picksRoundTripAndJunkIsDropped()
	{
		final ReferencePrices list = ReferencePrices.shipped();
		final Map<Integer, Integer> picks = new LinkedHashMap<>();
		picks.put(28285, 28307);
		picks.put(23962, 23685);
		final String stored = ReferencePrices.format(picks);
		assertEquals("23962=23685,28285=28307", stored);
		assertEquals(picks, list.parse(stored));
		assertEquals(picks, list.parse("x, 23962=23685,23962=4151,995=1,=,1=2=3,28285 = 28307,23964=q"));
		assertTrue(list.parse(null).isEmpty());
		assertTrue(list.parse("").isEmpty());
	}
}
