package dev.ikechi.lendflow.auth.demo;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

import dev.ikechi.lendflow.auth.DemoAccounts;
import dev.ikechi.lendflow.user.Role;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The three one-click demo accounts. They have no password, so they can only be reached through
 * demo-login. Fictional people at example.com, which the mailer never sends to.
 *
 * <p>The full deterministic demo seeder (borrowers, applications, loans) replaces this later; the
 * accounts and approval limits stay the same.
 */
@Component
@Profile("demo")
@Order(1)
public class DemoUsers implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoUsers.class);

	public record Account(Role role, String email, String fullName, BigDecimal approvalLimit) {
	}

	public static final List<Account> ACCOUNTS = List.of(
			new Account(Role.BORROWER, DemoAccounts.BORROWER, "Jordan Avery", new BigDecimal("0.00")),
			new Account(Role.LOAN_OFFICER, DemoAccounts.OFFICER, "Sam Okafor", new BigDecimal("10000.00")),
			new Account(Role.ADMIN, DemoAccounts.ADMIN, "Morgan Chen", new BigDecimal("100000.00")));

	private final UserRepository users;

	private final Clock clock;

	public DemoUsers(UserRepository users, Clock clock) {
		this.users = users;
		this.clock = clock;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		ensureAccounts();
	}

	/** Creates the demo accounts, or resets their name, role and limit if they drifted. Idempotent. */
	@Transactional
	public void ensureAccounts() {
		for (Account account : ACCOUNTS) {
			users.findByEmail(account.email()).ifPresentOrElse(
					existing -> existing.update(account.fullName(), account.role(), account.approvalLimit()),
					() -> users.save(new User(account.email(), null, account.fullName(), account.role(),
							account.approvalLimit(), clock.instant())));
		}
		log.info("Demo accounts ready: {}", ACCOUNTS.stream().map(a -> a.role().name()).toList());
	}

	/** The demo account for a role, recreated first if a demo reset has just wiped the table. */
	@Transactional
	public User user(Role role) {
		String email = accountFor(role).email();
		return users.findByEmail(email).orElseGet(() -> {
			ensureAccounts();
			return users.findByEmail(email).orElseThrow();
		});
	}

	public static Account accountFor(Role role) {
		return ACCOUNTS.stream().filter(a -> a.role() == role).findFirst().orElseThrow();
	}

}
