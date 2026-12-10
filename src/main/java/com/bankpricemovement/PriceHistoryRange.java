package com.bankpricemovement;

/**
 * The five ranges of an open Items row's price chart (release 1.3.0): the button's label, the wiki timeseries step the range
 * is drawn from and how many days back from the series' last point it reaches. A row opens on 30d until the player
 * picks another on it; the window chips above have no say. They share three steps (1d and 7d hourly, 30d and 90d six-hourly, 180d daily), so one item costs at most three requests.
 */
enum PriceHistoryRange {
	D1("1d", "1h", 1),
	D7("7d", "1h", 7),
	D30("30d", "6h", 30),
	D90("90d", "6h", 90),
	D180("180d", "24h", 180);

	final String label;
	final String step;
	final int days;

	PriceHistoryRange(String label, String step, int days) {
		this.label = label;
		this.step = step;
		this.days = days;
	}
}
