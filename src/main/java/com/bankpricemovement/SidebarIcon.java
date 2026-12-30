package com.bankpricemovement;

/**
 * The pictures the sidebar button can wear (1.4.0): three, each with the 2h coin and without it. RuneLite stores the
 * NAMES, so they never change; its settings page and the settings menu print the words.
 */
public enum SidebarIcon {
	BARS_COIN("Bars with 2h coin", true),
	BARS("Bars only", false),
	STACKS_COIN("Stacks with 2h coin", true),
	STACKS("Stacks only", false),
	MONEYBAG_COIN("Bag with 2h coin", true),
	MONEYBAG("Bag only", false);

	static final SidebarIcon DEFAULT = BARS_COIN;

	private final String words;
	final boolean coin;

	SidebarIcon(String words, boolean coin) {
		this.words = words;
		this.coin = coin;
	}

	@Override
	public String toString() { return words; }
}
