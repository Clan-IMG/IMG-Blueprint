package net.clanimg.blueprint.bank;

/** Einfaches Eingabefeld im Bank-Stil (Text oder nur Ziffern), Eingabe immer am Ende. */
final class TextField {
	final String placeholder;
	final int maxLength;
	final boolean numeric;
	private String value = "";

	TextField(String placeholder, int maxLength, boolean numeric) {
		this.placeholder = placeholder;
		this.maxLength = maxLength;
		this.numeric = numeric;
	}

	String value() {
		return value;
	}

	void set(String text) {
		value = "";
		type(text);
	}

	void clear() {
		value = "";
	}

	void type(String text) {
		StringBuilder out = new StringBuilder(value);
		for (int i = 0; i < text.length() && out.length() < maxLength; i++) {
			char c = text.charAt(i);
			if (numeric ? Character.isDigit(c) : (c >= ' ' && c != 0x7F && c != '§')) {
				if (numeric && out.length() == 0 && c == '0') {
					continue; // keine führenden Nullen
				}
				out.append(c);
			}
		}
		value = out.toString();
	}

	void backspace(boolean word) {
		if (value.isEmpty()) {
			return;
		}
		if (!word) {
			value = value.substring(0, value.length() - 1);
			return;
		}
		String trimmed = value.stripTrailing();
		int cut = trimmed.lastIndexOf(' ');
		value = cut < 0 ? "" : trimmed.substring(0, cut + 1);
	}

	long number() {
		if (!numeric || value.isEmpty()) {
			return 0;
		}
		try {
			return Long.parseLong(value);
		} catch (NumberFormatException e) {
			return Long.MAX_VALUE;
		}
	}

	/** Anzeige: Zahlen mit Tausenderpunkten. */
	String display() {
		return numeric && !value.isEmpty() ? BankData.group(number()) : value;
	}
}
