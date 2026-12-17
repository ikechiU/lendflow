package dev.ikechi.lendflow.auth.demo;

import java.math.BigDecimal;
import java.time.Clock;

import dev.ikechi.lendflow.application.ApplicationDtos.DraftRequest;
import dev.ikechi.lendflow.application.ApplicationService;
import dev.ikechi.lendflow.application.CreditCheckService;
import dev.ikechi.lendflow.auth.DemoAccounts;
import dev.ikechi.lendflow.application.EmploymentStatus;
import dev.ikechi.lendflow.application.LoanApplicationRepository;
import dev.ikechi.lendflow.loan.LoanDtos.RepaymentRequest;
import dev.ikechi.lendflow.loan.LoanRepository;
import dev.ikechi.lendflow.loan.LoanService;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.domain.finance.FeeType;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.product.ProductDtos.Fee;
import dev.ikechi.lendflow.product.ProductDtos.ProductRequest;
import dev.ikechi.lendflow.product.ProductService;
import dev.ikechi.lendflow.servicing.ServicingRun;
import dev.ikechi.lendflow.servicing.ServicingService;
import dev.ikechi.lendflow.timemachine.TimeMachine;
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

/**
 * The demo's starting state: products, a year of lending, and an application queue, so every role has
 * something to do on first click. Runs after {@link DemoUsers} at startup when there are no
 * applications yet, and again after every demo reset.
 *
 * <p>The year of lending is a {@link LoanBook}, written straight to the tables. The borrowers people
 * are sent to by name go through the real services, so their snapshots, approvals, schedules and
 * audit trail are exactly what the app would produce. Loans that should have a past are created by moving
 * the time machine back first: Taylor's auto loan is a month behind, Quinn's weekly loan has missed
 * two payments after making one, and Jordan (the demo borrower) is up to date. Servicing then runs for
 * today, so the overdue flags and late fees are in place before anyone signs in.
 *
 * <p>Two queued applications are above the officer's $10,000 limit, so the maker-checker flow is
 * visible straight away.
 */
@Component
@Profile("demo")
@Order(2)
public class DemoData implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoData.class);

	private final ProductService productService;

	private final LoanProductRepository products;

	private final ApplicationService applications;

	private final LoanApplicationRepository applicationRows;

	private final UserRepository users;

	private final Clock clock;

	private final LoanService loans;

	private final LoanRepository loanRows;

	private final TimeMachine timeMachine;

	private final ServicingService servicing;

	private final BusinessClock businessClock;

	private final CreditCheckService creditChecks;

	private final LoanBookWriter book;

	public DemoData(ProductService productService, LoanProductRepository products, ApplicationService applications,
			LoanApplicationRepository applicationRows, UserRepository users, Clock clock, LoanService loans,
			LoanRepository loanRows, TimeMachine timeMachine, ServicingService servicing,
			BusinessClock businessClock, CreditCheckService creditChecks, LoanBookWriter book) {
		this.book = book;
		this.productService = productService;
		this.products = products;
		this.applications = applications;
		this.applicationRows = applicationRows;
		this.users = users;
		this.clock = clock;
		this.loans = loans;
		this.loanRows = loanRows;
		this.timeMachine = timeMachine;
		this.servicing = servicing;
		this.businessClock = businessClock;
		this.creditChecks = creditChecks;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (applicationRows.count() == 0) {
			seed();
		}
		else {
			seedProducts();
		}
	}

	/** Seeds everything into an empty database. Leaves the time machine at today (offset 0). */
	public void seed() {
		seedProducts();
		book.write(new LoanBook.Staff(userId(DemoAccounts.OFFICER), userId(DemoAccounts.ADMIN)));
		try {
			seedStory();
		}
		finally {
			timeMachine.setOffsetDays(0);
		}
		seedQueue();
		servicing.run(businessClock.today(), ServicingRun.Kind.SCHEDULED, null);
		log.info("Demo data seeded");
	}

	/** Three loans with different histories, each created on its own past business date. */
	void seedStory() {
		long officer = userId(DemoAccounts.OFFICER);
		long admin = userId(DemoAccounts.ADMIN);

		// Day -60: Taylor's auto loan. Monthly, nothing paid: the first payment is a month overdue.
		at(-60);
		long taylor = submitted(borrower("taylor.brooks@example.com", "Taylor Brooks"), productId("AUTO"), "12500.00",
				48, "Commuter car", "6400.00", "250.00", "1350.00");
		applications.approve(admin, taylor, "Strong file.");
		loans.disburse(admin, taylor);

		// Day -40: the demo borrower's personal loan. The first payment was made on its due date.
		at(-40);
		long jordan = submitted(userId(DemoAccounts.BORROWER), productId("PERSONAL"), "3000.00", 12,
				"Laptop and desk for a new job", "5400.00", "350.00", "1450.00");
		applications.approve(officer, jordan, "Small amount, DTI fine.");
		long jordanLoan = loans.disburse(officer, jordan).id();

		// Day -25: Quinn's weekly business loan. Paid the first week, then missed two.
		at(-25);
		long quinn = submitted(borrower("quinn.harper@example.com", "Quinn Harper"), productId("BUSINESS_WEEKLY"),
				"4000.00", 26, "Equipment for a food truck", "4800.00", "300.00", "1100.00");
		applications.approve(officer, quinn, "Two years of takings on file.");
		long quinnLoan = loans.disburse(officer, quinn).id();

		at(-18);
		payOneInstallment(officer, quinnLoan, "Week 1, card");
		at(-10);
		payOneInstallment(officer, jordanLoan, "First payment, bank transfer");
	}

	/** Today's queue: waiting for an officer, for a second approval, and some decided history. */
	void seedQueue() {
		long personal = productId("PERSONAL");
		long auto = productId("AUTO");
		long business = productId("BUSINESS_WEEKLY");
		long officer = userId(DemoAccounts.OFFICER);

		// The demo borrower's own application, waiting for an officer.
		submitted(userId(DemoAccounts.BORROWER), personal, "6000.00", 24, "Consolidate two credit cards", "5400.00",
				"350.00", "1450.00");

		// The officer can approve these alone ($10,000 limit).
		submitted(borrower("riley.thompson@example.com", "Riley Thompson"), personal, "7500.00", 36,
				"Kitchen renovation", "5800.00", "300.00", "1500.00");
		submitted(borrower("drew.patel@example.com", "Drew Patel"), business, "9000.00", 52,
				"Stock for the holiday season", "4100.00", "900.00", "1200.00");

		// Above the officer's limit: approving moves it to PENDING_SECOND_APPROVAL.
		submitted(borrower("avery.nguyen@example.com", "Avery Nguyen"), auto, "24000.00", 60, "Used SUV", "7900.00",
				"420.00", "1900.00");

		// Already approved once by the officer; waiting for the admin's second approval.
		long pending = submitted(borrower("casey.martin@example.com", "Casey Martin"), personal, "18000.00", 48,
				"Wedding and moving costs", "8300.00", "600.00", "2100.00");
		creditChecks.run(officer, pending);
		applications.approve(officer, pending, "Income and employment verified. Above my limit.");

		// History: declined.
		long declined = submitted(borrower("sydney.clarke@example.com", "Sydney Clarke"), personal, "15000.00", 24,
				"Holiday", "3200.00", "700.00", "1300.00");
		creditChecks.run(officer, declined);
		applications.decline(officer, declined, "DTI well above policy, and an account in collection.");
	}

	private void at(int daysFromToday) {
		timeMachine.setOffsetDays(daysFromToday);
	}

	private void payOneInstallment(long officer, long loanId, String note) {
		BigDecimal installment = loanRows.findById(loanId).orElseThrow().getInstallmentAmount();
		loans.recordRepayment(officer, loanId, new RepaymentRequest(installment, null, note),
				"demo-seed-" + loanId + "-" + timeMachine.offsetDays());
	}

	void seedProducts() {
		product("PERSONAL", "Personal loan", "Fixed monthly payments for debt consolidation, moves or big purchases.",
				"1000.00", "35000.00", 6, 60, Frequency.MONTHLY, InterestMethod.REDUCING_BALANCE, "12.99",
				new Fee(FeeType.PERCENT, new BigDecimal("2")));
		product("AUTO", "Auto loan", "New or used vehicles, with terms up to six years.", "5000.00", "75000.00", 12, 72,
				Frequency.MONTHLY, InterestMethod.REDUCING_BALANCE, "7.49", new Fee(FeeType.FLAT, new BigDecimal("150.00")));
		product("BUSINESS_WEEKLY", "Small business cash-flow loan",
				"Weekly repayments that match takings. Flat interest, so the APR is well above the nominal rate.",
				"2000.00", "50000.00", 26, 104, Frequency.WEEKLY, InterestMethod.FLAT, "9.5",
				new Fee(FeeType.PERCENT, new BigDecimal("1.5")));
	}

	private void product(String code, String name, String description, String min, String max, int minTerm,
			int maxTerm, Frequency frequency, InterestMethod method, String ratePercent, Fee fee) {
		if (products.existsByCode(code)) {
			return;
		}
		productService.create(new ProductRequest(code, name, description, new BigDecimal(min), new BigDecimal(max),
				minTerm, maxTerm, frequency, method, new BigDecimal(ratePercent), fee, 3, new BigDecimal("5"), true,
				null));
	}

	private long submitted(long borrowerId, long productId, String amount, int term, String purpose, String income,
			String debt, String housing) {
		long id = applications.create(borrowerId, new DraftRequest(productId, new BigDecimal(amount), term, purpose,
				EmploymentStatus.EMPLOYED, new BigDecimal(income), new BigDecimal(debt), new BigDecimal(housing)))
			.id();
		applications.submit(borrowerId, id);
		return id;
	}

	private long borrower(String email, String fullName) {
		return users.findByEmail(email)
			.orElseGet(() -> users.save(new User(email, null, fullName, Role.BORROWER, BigDecimal.ZERO, clock.instant())))
			.getId();
	}

	private long userId(String email) {
		return users.findByEmail(email).orElseThrow().getId();
	}

	private long productId(String code) {
		return products.findAll().stream().filter(p -> p.getCode().equals(code)).findFirst().orElseThrow().getId();
	}

}
