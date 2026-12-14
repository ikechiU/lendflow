package dev.ikechi.lendflow.auth;

import java.util.Set;

import dev.ikechi.lendflow.user.User;

/**
 * The emails of the three one-click demo accounts. Available in every profile so responses can flag
 * them; the accounts themselves only exist when the demo profile creates them.
 */
public final class DemoAccounts {

	public static final String BORROWER = "borrower@example.com";

	public static final String OFFICER = "officer@example.com";

	public static final String ADMIN = "admin@example.com";

	private static final Set<String> EMAILS = Set.of(BORROWER, OFFICER, ADMIN);

	private DemoAccounts() {
	}

	/**
	 * A demo account has one of these emails and no password. Checking both keeps a registered user who
	 * happens to use one of these addresses from being treated as a demo account.
	 */
	public static boolean isDemo(User user) {
		return user.getPasswordHash() == null && EMAILS.contains(user.getEmail());
	}

}
