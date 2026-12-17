package dev.ikechi.lendflow.bureau;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

import dev.ikechi.lendflow.domain.credit.CreditReport;
import dev.ikechi.lendflow.domain.credit.Tradeline;
import dev.ikechi.lendflow.domain.credit.Tradeline.Kind;
import dev.ikechi.lendflow.domain.credit.Tradeline.Status;
import org.springframework.stereotype.Component;

/**
 * A made-up bureau. It never contacts anyone and every figure is invented. The same person always
 * gets the same accounts: the seeded demo borrowers have fixed files that each show something
 * different, and anyone else gets a file drawn from their email address.
 *
 * <p>The score follows from the accounts with a simple public formula, so a report always makes
 * sense. It is not how any real bureau scores people.
 */
@Component
public class MockCreditBureau implements CreditBureauClient {

	static final String PROVIDER = "Mock Credit Bureau";

	/** Accounts are dated back from here, so a person's file doesn't change with the day. */
	private static final LocalDate EPOCH = LocalDate.of(2026, 1, 1);

	/** Score points lost, from 850. */
	private static final int FULL_UTILIZATION = 160, LATE_PAYMENT = 35, MAX_LATE = 175, IN_COLLECTION = 110,
			INQUIRY = 8, MAX_INQUIRY = 40;

	private record File(int inquiries, List<Tradeline> tradelines) {
	}

	@Override
	public CreditReport pull(Inquiry inquiry) {
		String person = inquiry.email().trim().toLowerCase(Locale.ROOT);
		File file = file(person);
		UUID reference = UUID.nameUUIDFromBytes((person + "|" + inquiry.asOf()).getBytes(StandardCharsets.UTF_8));
		return new CreditReport(PROVIDER, "MOCK-" + reference.toString().substring(0, 8).toUpperCase(Locale.ROOT),
				score(file, inquiry.asOf()), file.inquiries(), file.tradelines());
	}

	private static File file(String person) {
		return switch (person) {
			// Agrees with the application: $350 a month.
			case "borrower@example.com" -> new File(2, List.of(card("Harbour Card", 60, 6000, 1900, 75, 0),
					loan(Kind.AUTO, "Northway Auto Finance", 30, 16500, 8200, 275, 0)));
			// Long, clean history.
			case "riley.thompson@example.com" -> new File(0, List.of(card("Harbour Card", 130, 12000, 900, 50, 0),
					loan(Kind.STUDENT, "Campus Lending", 96, 24000, 7100, 250, 0),
					loan(Kind.MORTGAGE, "First Maple Mortgage", 64, 210000, 184000, 1500, 0)));
			// Cards near their limits and a late payment.
			case "drew.patel@example.com" -> new File(5, List.of(card("Harbour Card", 48, 8000, 7400, 240, 1),
					card("Pine Street Bank", 26, 5000, 4600, 160, 0),
					loan(Kind.AUTO, "Northway Auto Finance", 20, 27000, 19800, 500, 0)));
			// A $310 loan the application doesn't mention: $730 a month, not $420.
			case "avery.nguyen@example.com" -> new File(3, List.of(card("Pine Street Bank", 72, 10000, 2600, 90, 0),
					loan(Kind.STUDENT, "Campus Lending", 84, 30000, 12400, 330, 0),
					loan(Kind.PERSONAL, "Lakeside Loans", 7, 9000, 7900, 310, 0)));
			// Good enough for a second approver to agree with the first.
			case "casey.martin@example.com" -> new File(2, List.of(card("Harbour Card", 88, 15000, 4200, 150, 0),
					loan(Kind.AUTO, "Northway Auto Finance", 22, 31000, 21500, 450, 0)));
			// Declined: an account in collection and repeated late payments.
			case "sydney.clarke@example.com" -> new File(6, List.of(card("Pine Street Bank", 40, 6000, 5800, 190, 3),
					loan(Kind.PERSONAL, "Lakeside Loans", 18, 12000, 9700, 510, 2),
					new Tradeline(Kind.CREDIT_CARD, Status.IN_COLLECTION, "Corner Store Credit", EPOCH.minusMonths(34),
							cents(1500), cents(1480), cents(0), 0)));
			default -> invented(person);
		};
	}

	/** A file drawn from the email address. About one person in eight has no file at all. */
	private static File invented(String person) {
		Random random = new Random(UUID.nameUUIDFromBytes(person.getBytes(StandardCharsets.UTF_8)).getMostSignificantBits());
		if (random.nextInt(8) == 0) {
			return new File(0, List.of());
		}
		int trouble = random.nextInt(10);
		List<Tradeline> accounts = new ArrayList<>();
		int limit = 2000 + 1000 * random.nextInt(14);
		int balance = limit * ((trouble >= 7) ? 70 + random.nextInt(28) : 5 + random.nextInt(40)) / 100;
		accounts.add(card("Harbour Card", 14 + random.nextInt(120), limit, balance, Math.max(25, balance * 3 / 100),
				(trouble >= 7) ? 1 + random.nextInt(3) : 0));
		if (random.nextBoolean()) {
			int amount = 8000 + 1000 * random.nextInt(25);
			accounts.add(loan(Kind.AUTO, "Northway Auto Finance", 6 + random.nextInt(40), amount, amount * 6 / 10,
					amount * 2 / 100, 0));
		}
		if (random.nextInt(3) == 0) {
			accounts.add(loan(Kind.STUDENT, "Campus Lending", 40 + random.nextInt(60), 20000, 9000, 220, 0));
		}
		if (trouble == 9) {
			accounts.add(new Tradeline(Kind.PERSONAL, Status.IN_COLLECTION, "Lakeside Loans", EPOCH.minusMonths(30),
					cents(3000), cents(1900), cents(0), 0));
		}
		return new File(random.nextInt(5), accounts);
	}

	/** 850 less points for card use, late payments, collections, a short history and recent inquiries. */
	private static Integer score(File file, LocalDate asOf) {
		if (file.tradelines().isEmpty()) {
			return null;
		}
		CreditReport accounts = new CreditReport(PROVIDER, "unscored", null, file.inquiries(), file.tradelines());
		BigDecimal used = accounts.cardUtilization();
		int lost = (used == null) ? 0
				: used.min(BigDecimal.ONE).multiply(BigDecimal.valueOf(FULL_UTILIZATION))
					.setScale(0, RoundingMode.HALF_UP).intValue();
		lost += Math.min(MAX_LATE, LATE_PAYMENT * accounts.latePayments());
		lost += IN_COLLECTION * accounts.inCollection();
		lost += Math.min(MAX_INQUIRY, INQUIRY * file.inquiries());
		double months = file.tradelines().stream()
			.mapToLong(t -> ChronoUnit.MONTHS.between(t.openedOn(), asOf))
			.average().orElse(0);
		lost += (months < 24) ? 60 : (months < 60) ? 30 : 0;
		return Math.max(CreditReport.MIN_SCORE, CreditReport.MAX_SCORE - lost);
	}

	private static Tradeline card(String lender, int monthsOpen, int limit, int balance, int payment, int late) {
		return loan(Kind.CREDIT_CARD, lender, monthsOpen, limit, balance, payment, late);
	}

	private static Tradeline loan(Kind kind, String lender, int monthsOpen, int amount, int balance, int payment,
			int late) {
		return new Tradeline(kind, Status.OPEN, lender, EPOCH.minusMonths(monthsOpen), cents(amount), cents(balance),
				cents(payment), late);
	}

	private static BigDecimal cents(int dollars) {
		return BigDecimal.valueOf(dollars).setScale(2);
	}

}
