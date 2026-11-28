package pl.catalog.product;

/** EAN-13: 12 data digits + a check digit (weights 1,3,1,3,... from the left). */
public final class Ean13 {

	private Ean13() {
	}

	public static int checkDigit(String first12Digits) {
		if (first12Digits.length() != 12 || !first12Digits.chars().allMatch(Character::isDigit)) {
			throw new IllegalArgumentException("Expected 12 digits: " + first12Digits);
		}
		int sum = 0;
		for (int i = 0; i < 12; i++) {
			int digit = first12Digits.charAt(i) - '0';
			sum += (i % 2 == 0) ? digit : digit * 3;
		}
		return (10 - sum % 10) % 10;
	}

	public static String withCheckDigit(String first12Digits) {
		return first12Digits + checkDigit(first12Digits);
	}

	public static boolean isValid(String ean) {
		if (ean == null || ean.length() != 13 || !ean.chars().allMatch(Character::isDigit)) {
			return false;
		}
		return checkDigit(ean.substring(0, 12)) == ean.charAt(12) - '0';
	}
}
