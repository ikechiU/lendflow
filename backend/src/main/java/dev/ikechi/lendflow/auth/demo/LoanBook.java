package dev.ikechi.lendflow.auth.demo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import dev.ikechi.lendflow.application.EmploymentStatus;
import dev.ikechi.lendflow.domain.application.ApplicationStatus;
import dev.ikechi.lendflow.domain.finance.DebtToIncome;
import dev.ikechi.lendflow.domain.finance.Delinquency;
import dev.ikechi.lendflow.domain.finance.Frequency;
import dev.ikechi.lendflow.domain.finance.InterestMethod;
import dev.ikechi.lendflow.domain.finance.LoanQuote;
import dev.ikechi.lendflow.domain.finance.LoanTerms;
import dev.ikechi.lendflow.domain.finance.Money;
import dev.ikechi.lendflow.domain.finance.OriginationFee;
import dev.ikechi.lendflow.domain.finance.Payoff;

/**
 * Twelve months of made-up lending: the borrowers, applications, loans, payments and collection calls
 * behind the demo dashboard. A fixed seed makes it the same book after every reset, shifted to end
 * today. Pure: it computes the rows and {@link LoanBookWriter} stores them, because creating 600
 * applications one request at a time through the services would make every reset slow.
 *
 * <p>The money is not made up: schedules, APRs, debt-to-income, late fees and payoffs all come from
 * the same domain classes the services use.
 *
 * <p>Late loans are picked by balance until each aging bucket holds its {@linkplain #LATE share} of
 * the outstanding principal, so portfolio at risk stays the same whatever day the demo is reset.
 */
final class LoanBook {

	static final long SEED = 20260214L;

	static final int BORROWERS = 292;

	static final int DISBURSED = 447;

	static final int DECLINED = 92;

	static final int WITHDRAWN = 47;

	/** Approved in the last two days and not paid out yet. */
	static final int APPROVED = 5;

	static final int EARLY_PAYOFFS = 45;

	/** The reserved example.com domain: nobody can own these addresses. Also marks who pays on their own. */
	static final String EMAIL_DOMAIN = "@book.example.com";

	private static final int FIRST_DAY = 366;

	private static final BigDecimal OFFICER_LIMIT = new BigDecimal("10000.00");

	/** Days past due, and the share of outstanding principal that is that late. PAR 30 is the first three. */
	private record Late(int from, int to, double share) {
	}

	private static final List<Late> LATE = List.of(new Late(92, 170, 0.015), new Late(62, 89, 0.020),
			new Late(32, 59, 0.035), new Late(2, 28, 0.050));

	record Product(String code, long id, BigDecimal minAmount, BigDecimal annualRate, Frequency frequency, InterestMethod method,
			OriginationFee fee, Delinquency.Policy lateFees) {
	}

	/** Who decides, records payments and makes calls. */
	record Staff(long officer, long admin) {
	}

	record Event(Long actor, String action, String from, String to, String note, Instant at) {
	}

	record Borrower(String email, String fullName, EmploymentStatus employment, BigDecimal income, BigDecimal housing,
			Instant joined) {
	}

	record Approval(long approver, int level, String decision, String note, Instant at) {
	}

	record Application(int borrower, Product product, ApplicationStatus status, BigDecimal amount, int term,
			String purpose, BigDecimal debt, LoanQuote quote, BigDecimal dti, Instant createdAt, Instant submittedAt,
			Instant decidedAt, Instant updatedAt, List<Approval> approvals, List<Event> events) {
	}

	record Allocation(int installment, BigDecimal penalty, BigDecimal interest, BigDecimal principal) {
	}

	record Payment(BigDecimal amount, LocalDate receivedOn, String note, Instant at, List<Allocation> allocations) {
	}

	record Call(String outcome, BigDecimal promised, LocalDate promisedDate, String note, LocalDate on, Instant at) {
	}

	/** One installment as it stands today. */
	static final class Row {

		final int number;

		final LocalDate due;

		final BigDecimal principal;

		final BigDecimal interest;

		BigDecimal penalty = Money.ZERO;

		BigDecimal waived = Money.ZERO;

		boolean overdue;

		Instant feeAt;

		LocalDate paidOn;

		Row(int number, LocalDate due, BigDecimal principal, BigDecimal interest) {
			this.number = number;
			this.due = due;
			this.principal = principal;
			this.interest = interest;
		}

		String status() {
			return (paidOn != null) ? "PAID" : overdue ? "OVERDUE" : "DUE";
		}

	}

	/** A loan and everything that happened to it. {@code application} indexes {@link #applications}. */
	static final class Loan {

		final int application;

		final LoanQuote quote;

		final LocalDate disbursedOn;

		final long disbursedBy;

		final Instant createdAt;

		final List<Row> rows;

		final List<Payment> payments = new ArrayList<>();

		final List<Call> calls = new ArrayList<>();

		final List<Event> events = new ArrayList<>();

		LocalDate closedOn;

		Loan(int application, LoanQuote quote, LocalDate disbursedOn, long disbursedBy, Instant createdAt) {
			this.application = application;
			this.quote = quote;
			this.disbursedOn = disbursedOn;
			this.disbursedBy = disbursedBy;
			this.createdAt = createdAt;
			this.rows = quote.schedule()
				.installments()
				.stream()
				.map(i -> new Row(i.number(), i.dueDate(), i.principal(), i.interest()))
				.toList();
		}

		LocalDate maturity() {
			return rows.getLast().due;
		}

		/** Principal left on {@code today} if every payment from installment {@code stopped} on is missed. */
		BigDecimal principalFrom(int stopped) {
			return rows.subList(stopped, rows.size()).stream().map(r -> r.principal).reduce(Money.ZERO, BigDecimal::add);
		}

		Instant updatedAt() {
			return events.getLast().at();
		}

	}

	final List<Borrower> borrowers = new ArrayList<>();

	final List<Application> applications = new ArrayList<>();

	final List<Loan> loans = new ArrayList<>();

	private final LocalDate today;

	private final Instant now;

	private final ZoneId zone;

	private final Map<String, Product> products;

	private final Staff staff;

	private final DebtToIncome.Thresholds thresholds;

	private final Random random = new Random(SEED);

	private LoanBook(LocalDate today, Instant now, ZoneId zone, Map<String, Product> products, Staff staff,
			DebtToIncome.Thresholds thresholds) {
		this.today = today;
		this.now = now;
		this.zone = zone;
		this.products = products;
		this.staff = staff;
		this.thresholds = thresholds;
	}

	static LoanBook generate(LocalDate today, Instant now, ZoneId zone, Map<String, Product> products, Staff staff,
			DebtToIncome.Thresholds thresholds) {
		LoanBook book = new LoanBook(today, now, zone, products, staff, thresholds);
		book.lend();
		book.repay();
		return book;
	}

	// ---- applications -----------------------------------------------------------------------------

	private record Profile(String name, EmploymentStatus employment, BigDecimal income, BigDecimal housing) {
	}

	private void lend() {
		int total = DISBURSED + DECLINED + WITHDRAWN;
		List<ApplicationStatus> outcomes = new ArrayList<>();
		outcomes.addAll(Collections.nCopies(DISBURSED, ApplicationStatus.DISBURSED));
		outcomes.addAll(Collections.nCopies(DECLINED, ApplicationStatus.DECLINED));
		outcomes.addAll(Collections.nCopies(WITHDRAWN, ApplicationStatus.WITHDRAWN));
		Collections.shuffle(outcomes, random);
		outcomes.addAll(Collections.nCopies(APPROVED, ApplicationStatus.APPROVED));

		List<Profile> profiles = profiles();
		// Everyone applies once; the rest are repeat borrowers.
		List<Integer> applicants = new ArrayList<>(IntStream.range(0, BORROWERS).boxed().toList());
		while (applicants.size() < outcomes.size()) {
			applicants.add(random.nextInt(BORROWERS));
		}
		Collections.shuffle(applicants, random);

		Map<Integer, Integer> joined = new HashMap<>();
		for (int i = 0; i < outcomes.size(); i++) {
			// Lending grows over the year: about four times as much in the last month as in the first.
			double position = (i + random.nextDouble()) / total;
			int daysAgo = (i < total) ? 5 + (int) Math.round((FIRST_DAY - 5) * (1 - StrictMath.pow(position, 0.7))) : 3;
			Profile profile = profiles.get(applicants.get(i));
			LocalDate day = today.minusDays(daysAgo);
			int borrower = joined.computeIfAbsent(applicants.get(i), key -> {
				borrowers.add(new Borrower(email(profile.name()), profile.name(), profile.employment(), profile.income(),
						profile.housing(), at(day, 8, random.nextInt(60))));
				return borrowers.size() - 1;
			});
			apply(borrower, outcomes.get(i), day);
		}
	}

	private void apply(int index, ApplicationStatus outcome, LocalDate day) {
		Borrower borrower = borrowers.get(index);
		String code = weighted(List.of("PERSONAL", "AUTO", "BUSINESS_WEEKLY"), 50, 27, 23);
		Product product = products.get(code);
		BigDecimal amount = switch (code) {
			case "PERSONAL" -> amount(2_000, 24_000, 500);
			case "AUTO" -> amount(8_000, 42_000, 500);
			default -> amount(3_000, 28_000, 500);
		};
		int term = switch (code) {
			case "PERSONAL" -> weighted(List.of(6, 9, 12, 18, 24, 36, 48), 8, 8, 18, 16, 22, 18, 10);
			case "AUTO" -> weighted(List.of(36, 48, 60, 72), 20, 30, 35, 15);
			default -> weighted(List.of(26, 39, 52, 78), 30, 25, 30, 15);
		};
		String purpose = pick(PURPOSES.get(code));
		BigDecimal debt = Money.cents(BigDecimal.valueOf(10L * random.nextInt(4, 55)));
		boolean tooMuchDebt = outcome == ApplicationStatus.DECLINED && random.nextInt(100) < 70;
		int decisionDays = 1 + random.nextInt(2);
		LocalDate disbursedOn = day.plusDays(decisionDays + random.nextInt(2));

		Quoted quoted = quote(product, amount, term, debt, borrower, disbursedOn);
		// A declined file is over the limit, or fails for another reason; everything else is affordable.
		while (tooMuchDebt && quoted.dti().compareTo(thresholds.amberMax()) <= 0) {
			debt = debt.add(new BigDecimal("150.00"));
			quoted = quote(product, amount, term, debt, borrower, disbursedOn);
		}
		while (!tooMuchDebt && quoted.dti().compareTo(thresholds.amberMax()) > 0) {
			amount = roundTo(amount.multiply(new BigDecimal("0.8")), 100).max(product.minAmount());
			debt = Money.cents(debt.multiply(new BigDecimal("0.8")));
			quoted = quote(product, amount, term, debt, borrower, disbursedOn);
		}

		int id = applications.size();
		Instant created = at(day, 9 + random.nextInt(8), random.nextInt(45));
		Instant submitted = created.plus(4 + random.nextInt(11), ChronoUnit.MINUTES);
		List<Event> events = new ArrayList<>(List.of(
				new Event(null, "CREATED", null, "DRAFT", null, created),
				new Event(null, "SUBMITTED", "DRAFT", "SUBMITTED", null, submitted)));
		List<Approval> approvals = new ArrayList<>();
		LocalDate decisionDay = day.plusDays(decisionDays);
		Instant decided = at(decisionDay, 10 + random.nextInt(3), random.nextInt(60));
		Instant updated = decided;
		switch (outcome) {
			case WITHDRAWN -> events.add(new Event(null, "WITHDRAWN", "SUBMITTED", "WITHDRAWN", null, decided));
			case DECLINED -> {
				String note = tooMuchDebt
						? "Debt-to-income is " + percent(quoted.dti()) + ", above our " + percent(thresholds.amberMax()) + " limit."
						: pick(DECLINE_REASONS);
				approvals.add(new Approval(staff.officer(), 1, "DECLINED", note, decided));
				events.add(new Event(staff.officer(), "DECLINED", "SUBMITTED", "DECLINED", note, decided));
			}
			default -> {
				String note = pick(APPROVAL_NOTES);
				boolean second = amount.compareTo(OFFICER_LIMIT) > 0;
				approvals.add(new Approval(staff.officer(), 1, "APPROVED", note, decided));
				events.add(new Event(staff.officer(), second ? "FIRST_APPROVAL" : "APPROVED", "SUBMITTED",
						second ? "PENDING_SECOND_APPROVAL" : "APPROVED", note, decided));
				if (second) {
					decided = decided.plus(1 + random.nextInt(3), ChronoUnit.HOURS);
					approvals.add(new Approval(staff.admin(), 2, "APPROVED", null, decided));
					events.add(new Event(staff.admin(), "SECOND_APPROVAL", "PENDING_SECOND_APPROVAL", "APPROVED", null,
							decided));
				}
				updated = decided;
				if (outcome == ApplicationStatus.DISBURSED) {
					updated = at(disbursedOn, 16, random.nextInt(60));
					disburse(id, quoted.quote(), disbursedOn, updated);
				}
			}
		}
		applications.add(new Application(index, product, outcome, amount, term, purpose, debt, quoted.quote(),
				quoted.dti(), created, submitted, (outcome == ApplicationStatus.WITHDRAWN) ? null : decided, updated,
				approvals, events));
	}

	private record Quoted(LoanQuote quote, BigDecimal dti) {
	}

	private Quoted quote(Product p, BigDecimal amount, int term, BigDecimal debt, Borrower borrower, LocalDate day) {
		LoanQuote quote = LoanQuote
			.of(new LoanTerms(amount, p.annualRate(), term, p.frequency(), p.method(), p.fee(), day));
		BigDecimal dti = DebtToIncome.of(borrower.income(), debt, borrower.housing(),
				quote.schedule().installmentAmount(), p.frequency(), thresholds).ratio();
		return new Quoted(quote, dti);
	}

	private void disburse(int application, LoanQuote quote, LocalDate day, Instant at) {
		Loan loan = new Loan(application, quote, day, staff.officer(), at);
		loan.events.add(new Event(staff.officer(), "DISBURSED", null, "ACTIVE",
				"Paid out " + usd(quote.cost().netDisbursed()) + " (" + usd(quote.cost().fee()) + " fee)", at));
		loans.add(loan);
	}

	// ---- repayments -------------------------------------------------------------------------------

	private void repay() {
		Map<Loan, Integer> payoffs = payoffs();
		Map<Loan, Integer> stopped = late(payoffs.keySet());
		for (Loan loan : loans) {
			Delinquency.Policy policy = applications.get(loan.application).product().lateFees();
			boolean weekly = loan.quote.schedule().terms().frequency() == Frequency.WEEKLY;
			String method = weighted(List.of("Pre-authorized debit", "Bank transfer", "E-transfer"), 70, 15, 15);
			int until = payoffs.getOrDefault(loan, stopped.getOrDefault(loan, loan.rows.size()));
			LocalDate last = loan.disbursedOn;
			for (Row row : loan.rows) {
				// Drawn for every installment, so a loan's payment habits don't depend on today's date.
				int habit = random.nextInt(100);
				int days = (habit < 90) ? 0 : (habit < 96) ? 1 + habit % 3 : weekly ? 5 : 5 + habit % 4 * 2;
				if (row.number > until || row.due.isAfter(today)) {
					continue;
				}
				LocalDate paidOn = min(max(row.due.plusDays(days), last), today);
				last = paidOn;
				service(loan, row, policy, paidOn);
				pay(loan, row, paidOn, method);
			}
			if (payoffs.containsKey(loan)) {
				payOff(loan, max(loan.rows.get(until - 1).due.plusDays(weekly ? 3 : 12), last));
			}
			else if (stopped.containsKey(loan)) {
				loan.rows.subList(until, loan.rows.size())
					.stream()
					.filter(r -> r.due.isBefore(today))
					.forEach(r -> service(loan, r, policy, today));
				chase(loan, loan.rows.get(until));
			}
			else if (loan.rows.getLast().paidOn != null) {
				close(loan, loan.rows.getLast().paidOn);
			}
			loan.events.sort(Comparator.comparing(Event::at));
		}
	}

	/** Loans settled early, and after how many installments. */
	private Map<Loan, Integer> payoffs() {
		Map<Loan, Integer> chosen = new HashMap<>();
		for (Loan loan : shuffled(loans)) {
			int after = loan.rows.size() / 4 + 1;
			if (chosen.size() < EARLY_PAYOFFS && loan.rows.get(after - 1).due.plusDays(25).isBefore(today)
					&& after < loan.rows.size() - 1) {
				chosen.put(loan, after);
			}
		}
		return chosen;
	}

	/** Loans that stopped paying, and after how many installments, filled bucket by bucket. */
	private Map<Loan, Integer> late(Set<Loan> paidOff) {
		Map<Integer, Loan> latest = new HashMap<>();
		loans.forEach(l -> latest.put(applications.get(l.application).borrower(), l));
		List<Loan> active = loans.stream()
			.filter(l -> !paidOff.contains(l) && l.maturity().isAfter(today))
			.toList();
		double outstanding = active.stream()
			.mapToDouble(l -> l.principalFrom((int) l.rows.stream().filter(r -> !r.due.isAfter(today)).count()).doubleValue())
			.sum();
		// Only a borrower's newest loan goes bad: nobody lends more to someone who is months behind.
		List<Loan> candidates = new ArrayList<>(
				shuffled(active.stream().filter(latest::containsValue).toList()));
		Map<Loan, Integer> stopped = new HashMap<>();
		for (Late bucket : LATE) {
			double room = bucket.share() * outstanding;
			for (Loan loan : List.copyOf(candidates)) {
				int missed = firstMissed(loan, bucket);
				double principal = (missed < 0) ? Double.MAX_VALUE : loan.principalFrom(missed).doubleValue();
				// No single loan takes more than a third of a bucket, so each has several in it.
				if (principal <= room && principal <= bucket.share() * outstanding / 3) {
					room -= principal;
					stopped.put(loan, missed);
					candidates.remove(loan);
				}
			}
		}
		return stopped;
	}

	private int firstMissed(Loan loan, Late bucket) {
		for (int i = 0; i < loan.rows.size(); i++) {
			long days = ChronoUnit.DAYS.between(loan.rows.get(i).due, today);
			if (days >= bucket.from() && days <= bucket.to()) {
				return i;
			}
		}
		return -1;
	}

	/** What the nightly servicing did to an installment that was still unpaid up to {@code until}. */
	private void service(Loan loan, Row row, Delinquency.Policy policy, LocalDate until) {
		LocalDate late = row.due.plusDays(1);
		if (late.isAfter(until)) {
			return;
		}
		row.overdue = true;
		loan.events.add(new Event(null, "OVERDUE", null, null,
				"Payment " + row.number + " missed (due " + DAY.format(row.due) + ")", at(late, 0, 5)));
		LocalDate feeDay = row.due.plusDays(policy.graceDays() + 1L);
		if (feeDay.isAfter(until)) {
			return;
		}
		row.penalty = Delinquency
			.assess(new Delinquency.State(row.due, true, false, row.principal.add(row.interest)), policy, feeDay)
			.lateFee();
		row.feeAt = at(feeDay, 0, 5);
		loan.events.add(new Event(null, "LATE_FEE", null, null, String.format(Locale.US,
				"%s late fee on payment %d, %d days after the due date", usd(row.penalty), row.number,
				policy.graceDays() + 1), row.feeAt));
	}

	private void pay(Loan loan, Row row, LocalDate on, String method) {
		row.paidOn = on;
		received(loan, on, method, List.of(new Allocation(row.number, row.penalty, row.interest, row.principal)));
	}

	private void received(Loan loan, LocalDate on, String note, List<Allocation> allocations) {
		BigDecimal amount = allocations.stream()
			.map(a -> a.penalty().add(a.interest()).add(a.principal()))
			.reduce(Money.ZERO, BigDecimal::add);
		Instant at = at(on, 11, loan.application % 60);
		loan.payments.add(new Payment(amount, on, note, at, allocations));
		loan.events.add(new Event(staff.officer(), "REPAYMENT", null, null,
				usd(amount) + " received " + on + " · " + note, at));
	}

	private void payOff(Loan loan, LocalDate on) {
		List<Payoff.Line> lines = new ArrayList<>();
		LocalDate start = loan.disbursedOn;
		for (Row row : loan.rows) {
			if (row.paidOn == null) {
				lines.add(new Payoff.Line(row.number, row.number, start, row.due, row.penalty, row.interest, Money.ZERO,
						row.principal));
			}
			start = row.due;
		}
		Payoff.Quote quote = Payoff.of(lines, on);
		for (Payoff.Charge charge : quote.charges()) {
			Row row = loan.rows.get(charge.number() - 1);
			row.waived = charge.interestWaived();
			row.paidOn = on;
		}
		received(loan, on, "Early payoff", quote.charges()
			.stream()
			.map(c -> new Allocation(c.number(), c.penalty(), c.interest(), c.principal()))
			.toList());
		close(loan, on);
		loan.events.add(new Event(staff.officer(), "PAID_OFF", null, null, "Paid off early: " + usd(quote.total()) + ", "
				+ usd(quote.interestWaived()) + " interest waived", loan.payments.getLast().at()));
	}

	private void close(Loan loan, LocalDate on) {
		loan.closedOn = on;
		loan.events.add(new Event(staff.officer(), "CLOSED", "ACTIVE", "CLOSED", "Paid in full",
				loan.payments.getLast().at()));
	}

	/** The calls made about a late loan: no answer, then a message, then a conversation. */
	private void chase(Loan loan, Row missed) {
		BigDecimal owed = missed.principal.add(missed.interest).add(missed.penalty);
		int ending = random.nextInt(100);
		call(loan, missed.due.plusDays(5), "NO_ANSWER", "Called, no answer", null, null, null);
		call(loan, missed.due.plusDays(9), "LEFT_MESSAGE", "Left a message", null, null, null);
		LocalDate spoke = missed.due.plusDays(13);
		if (ending < 60) {
			LocalDate by = spoke.plusDays(10);
			call(loan, spoke, "PROMISE_TO_PAY", "Promise to pay " + usd(owed) + " by " + by, owed, by,
					pick(PROMISE_NOTES));
		}
		else if (ending < 90) {
			call(loan, spoke, "SPOKE", "Spoke with the borrower", null, null, pick(SPOKE_NOTES));
		}
		else {
			call(loan, spoke, "DISPUTE", "Borrower disputes the debt", null, null, "Says a payment was not credited.");
		}
		call(loan, missed.due.plusDays(40), "NO_ANSWER", "Called, no answer", null, null, null);
		call(loan, missed.due.plusDays(75), "LEFT_MESSAGE", "Left a message", null, null, "Final notice sent by post.");
	}

	private void call(Loan loan, LocalDate on, String outcome, String summary, BigDecimal promised, LocalDate by,
			String note) {
		if (!on.isBefore(today)) {
			return;
		}
		Instant at = at(on, 14, loan.application % 60);
		loan.calls.add(new Call(outcome, promised, by, note, on, at));
		loan.events.add(new Event(staff.officer(), "COLLECTION_NOTE", null, null,
				summary + ((note == null) ? "" : " · " + note), at));
	}

	// ---- draws ------------------------------------------------------------------------------------

	private List<Profile> profiles() {
		Set<String> names = new HashSet<>();
		List<Profile> profiles = new ArrayList<>();
		while (profiles.size() < BORROWERS) {
			String name = pick(FIRST_NAMES) + " " + pick(LAST_NAMES);
			if (!names.add(name)) {
				continue;
			}
			EmploymentStatus employment = weighted(
					List.of(EmploymentStatus.EMPLOYED, EmploymentStatus.SELF_EMPLOYED, EmploymentStatus.RETIRED), 72, 22, 6);
			BigDecimal income = amount(4_000, 11_500, 100);
			BigDecimal housing = roundTo(income.multiply(BigDecimal.valueOf(14 + random.nextInt(10), 2)), 10);
			profiles.add(new Profile(name, employment, income, housing));
		}
		return profiles;
	}

	private BigDecimal amount(int from, int to, int step) {
		return Money.cents(BigDecimal.valueOf(from + (long) step * random.nextInt((to - from) / step + 1)));
	}

	private <T> T pick(List<T> from) {
		return from.get(random.nextInt(from.size()));
	}

	private <T> T weighted(List<T> values, int... percents) {
		int draw = random.nextInt(100);
		for (int i = 0; i < percents.length; i++) {
			draw -= percents[i];
			if (draw < 0) {
				return values.get(i);
			}
		}
		throw new IllegalStateException("weights must add up to 100");
	}

	private List<Loan> shuffled(List<Loan> from) {
		List<Loan> copy = new ArrayList<>(from);
		Collections.shuffle(copy, random);
		return copy;
	}

	// ---- small helpers ----------------------------------------------------------------------------

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

	/** Never in the future: the demo may be reset before the hour a payment would have arrived. */
	private Instant at(LocalDate day, int hour, int minute) {
		Instant at = day.atTime(hour, minute).atZone(zone).toInstant();
		return at.isAfter(now) ? now : at;
	}

	private static LocalDate max(LocalDate a, LocalDate b) {
		return a.isAfter(b) ? a : b;
	}

	private static LocalDate min(LocalDate a, LocalDate b) {
		return a.isBefore(b) ? a : b;
	}

	private static BigDecimal roundTo(BigDecimal value, int step) {
		BigDecimal by = BigDecimal.valueOf(step);
		return Money.cents(value.divide(by, 0, RoundingMode.HALF_UP).multiply(by));
	}

	private static String usd(BigDecimal value) {
		return String.format(Locale.US, "$%,.2f", value);
	}

	private static String percent(BigDecimal ratio) {
		return ratio.movePointRight(2).setScale(1, RoundingMode.HALF_UP) + "%";
	}

	private static String email(String name) {
		return name.toLowerCase(Locale.ROOT).replace(' ', '.') + EMAIL_DOMAIN;
	}

	private static List<String> words(String text) {
		return Stream.of(text.trim().split("\\s+")).toList();
	}

	private static final List<String> FIRST_NAMES = words("""
			Amara Bilal Camille Dario Elin Farid Greta Hana Idris Jolene Kofi Leila Mateo Nadia Oren Priya Quentin
			Rosa Selim Tamsin Umar Vera Wendell Ximena Yusuf Zadie Anders Bianca Chidi Delphine Emeka Fiona Gavin
			Helene Imran Joanna Kamal Lorena Marek Noor Olive Pascal Rania Stellan Teresa Ulrika Viktor Winona Yara
			Zoltan Ayesha Benoit Corinne Dmitri Esme Femi Giselle Hamish Ines Jasper""");

	private static final List<String> LAST_NAMES = words("""
			Abara Bergstrom Castellan Dufresne Eklund Farrow Gagnier Haddock Ibekwe Jansson Kowalik Lachance Marchetti
			Nakagawa Oyelaran Pelletier Quigley Rosales Sandhu Thibault Underhill Vasquez Whitlock Yamada Zielinski
			Ashdown Bouchard Corrigan Delacroix Espinar Fairbank Grewal Holloway Iversen Jaramillo Kettering Lindqvist
			Mbele Northcott Ostrowski Paquette Rahimi Somerville Tremaine Ugarte Verhoeven Wexford Yilmaz Adeyemi
			Beaulieu Chaudhry Drummond Falkner Gilchrist Hartigan Karimi Langstrom Moncrieff Okoro Prescott""");

	private static final Map<String, List<String>> PURPOSES = Map.of(
			"PERSONAL", List.of("Consolidate credit cards", "Bathroom renovation", "Moving costs", "Dental work",
					"Tuition for a certificate course", "New furnace", "Family visit abroad", "Roof repairs",
					"Wedding", "Appliances for a new home"),
			"AUTO", List.of("Used sedan", "Family SUV", "Pickup for work", "Replace an ageing car", "Electric hatchback",
					"Minivan", "Commuter car"),
			"BUSINESS_WEEKLY", List.of("Stock for the season", "Second delivery van", "Café equipment",
					"Salon refurbishment", "Bridge a late invoice", "Market stall fit-out", "Point-of-sale system",
					"Tools for a new crew"));

	private static final List<String> APPROVAL_NOTES = List.of("Income and employment verified.",
			"Stable income, debts as declared.", "Pay stubs match the application.", "Comfortable debt-to-income.",
			"Documents complete.",
			"Bank statements checked.");

	private static final List<String> DECLINE_REASONS = List.of("Income could not be verified.",
			"Employment could not be confirmed.", "Documents were not provided within the deadline.",
			"Recent missed payments with another lender.");

	private static final List<String> PROMISE_NOTES = List.of("Waiting for payday.", "Changing banks, will transfer.",
			"Invoice due from a client next week.");

	private static final List<String> SPOKE_NOTES = List.of("Reduced hours at work. Asked for options.",
			"Says the debit bounced. Will check with the bank.", "Asked to be called back next week.");

}
