package com.bankpricemovement;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What a listed untradeable can be made into (1.4.0): the built-in {@code reference-prices.txt}. Immutable. */
final class ReferencePrices {
	private static final Logger log = LoggerFactory.getLogger(ReferencePrices.class);

	static final String FILE = "reference-prices.txt";

	/** One thing an item can be priced by. */
	static final class Option {
		final int productId;
		/** The level needed to make it; 0 = none. */
		final int level;
		final String words;
		/** The product, then the ingredients with a NEGATIVE quantity; amounts per ONE of the item. */
		final List<BankItem.Part> parts;

		private Option(int productId, int level, String words, List<BankItem.Part> parts) {
			this.productId = productId;
			this.level = level;
			this.words = words;
			this.parts = Collections.unmodifiableList(parts);
		}
	}

	private static ReferencePrices shipped;

	private final Map<Integer, List<Option>> options;

	private ReferencePrices(Map<Integer, List<Option>> options) { this.options = options; }

	/** The shipped list, read on the first call. */
	static synchronized ReferencePrices shipped() {
		if (shipped == null) {
			List<String> lines = new ArrayList<>();
			try (InputStream in = ReferencePrices.class.getResourceAsStream(FILE);
				BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
				for (String line = reader.readLine(); line != null; line = reader.readLine()) {
					lines.add(line);
				}
			} catch (IOException | RuntimeException e) {
				log.warn("bank-portfolio-tracker: could not read {}", FILE, e);
			}
			shipped = of(lines);
		}
		return shipped;
	}

	static ReferencePrices of(List<String> lines) {
		Map<Integer, List<Option>> read = new HashMap<>();
		for (String raw : lines) {
			String line = raw.trim();
			if (line.isEmpty() || line.startsWith("#")) { continue; }
			try {
				String[] cells = line.split("\\|");
				int itemId = Integer.parseInt(cells[0]);
				List<BankItem.Part> parts = new ArrayList<>(cells.length - 3);
				for (int i = 3; i < cells.length; i++) {
					String[] term = cells[i].split("[*/]");
					int id = Integer.parseInt(term[0]);
					BankItem.Part part = new BankItem.Part(Math.abs(id), Long.parseLong(term[1]), "");
					part.per = Long.parseLong(term[2]);
					if (id < 0) {
						part.quantity = -part.quantity;
					}
					parts.add(part);
				}
				Option option = new Option(parts.get(0).id, Integer.parseInt(cells[1]), cells[2], parts);
				read.computeIfAbsent(itemId, id -> new ArrayList<>()).add(option);
			} catch (RuntimeException e) {
				log.warn("bank-portfolio-tracker: bad line in {}: {}", FILE, line);
			}
		}
		read.replaceAll((id, list) -> Collections.unmodifiableList(list));
		return new ReferencePrices(read);
	}

	/** The item's options in file order; empty when it is not listed. */
	List<Option> options(int itemId) { return options.getOrDefault(itemId, Collections.<Option>emptyList()); }

	/** The option a row is priced by: its parts are exactly that option's. Null when it is priced by none. */
	@Nullable
	Option picked(MovementRow row) {
		if (row.source() != MovementRow.PriceSource.PARTS) { return null; }
		for (Option option : options(row.id())) {
			if (option.parts.equals(row.parts())) { return option; }
		}
		return null;
	}

	@Nullable
	Option find(int itemId, int productId) {
		for (Option option : options(itemId)) {
			if (option.productId == productId) { return option; }
		}
		return null;
	}

	/** The stored form of the picks, {@code item=product,...}; entries that name no option are dropped. */
	Map<Integer, Integer> parse(@Nullable String stored) {
		Map<Integer, Integer> picks = new TreeMap<>();
		if (stored == null) { return picks; }
		for (String entry : stored.split(",")) {
			String[] pair = entry.split("=");
			if (pair.length != 2) { continue; }
			try {
				int itemId = Integer.parseInt(pair[0].trim());
				int productId = Integer.parseInt(pair[1].trim());
				if (find(itemId, productId) != null) {
					picks.put(itemId, productId);
				}
			} catch (NumberFormatException junk) {
				// one bad entry, the rest stand
			}
		}
		return picks;
	}

	static String format(Map<Integer, Integer> picks) {
		StringBuilder out = new StringBuilder();
		for (Map.Entry<Integer, Integer> pick : new TreeMap<>(picks).entrySet()) {
			if (out.length() > 0) {
				out.append(',');
			}
			out.append(pick.getKey()).append('=').append(pick.getValue());
		}
		return out.toString();
	}
}
