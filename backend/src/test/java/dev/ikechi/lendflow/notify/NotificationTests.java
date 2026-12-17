package dev.ikechi.lendflow.notify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.user.Role;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessagePreparator;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Payment reminders, the Outbox, address confirmation and sending. Mailjet is a mock. */
@TestPropertySource(properties = { "app.mail.dispatch.enabled=false", "app.mail.from=LendFlow <reminders@example.net>",
		"spring.mail.username=test-user", "app.mail.only-to=", "app.mail.public-url=https://lendflow.test" })
class NotificationTests extends ApiTestSupport {

	@MockitoBean
	JavaMailSender mail;

	@Autowired
	ReminderService reminders;

	@Autowired
	EmailRecipients recipients;

	@Autowired
	EmailDispatcher dispatcher;

	@Autowired
	LoanProductRepository products;

	@Autowired
	BusinessClock clock;

	@Autowired
	JdbcClient jdbc;

	Session borrower;

	long loanId;

	LocalDate today;

	@BeforeEach
	void setUp() throws Exception {
		borrower = newBorrower();
		Session officer = newUser(Role.LOAN_OFFICER, "10000");
		long personal = products.findAll().stream().filter(p -> p.getCode().equals("PERSONAL")).findFirst()
			.orElseThrow().getId();
		String body = """
				{"productId": %d, "amount": 3000.00, "termCount": 6, "employmentStatus": "EMPLOYED",
				 "monthlyIncome": 6000.00, "monthlyDebtPayments": 0, "housingPayment": 1000.00}""".formatted(personal);
		long app = id(call(borrower, post("/api/v1/applications"), body));
		call(borrower, post("/api/v1/applications/" + app + "/submit")).andExpect(status().isOk());
		call(officer, post("/api/v1/applications/" + app + "/approve"), "{}").andExpect(status().isOk());
		loanId = id(call(officer, post("/api/v1/applications/" + app + "/disburse")).andExpect(status().isCreated()));
		today = clock.today();
		// Earlier tests leave emails queued; start each test with a clean send queue.
		jdbc.sql("UPDATE emails SET status = 'SKIPPED' WHERE status = 'PENDING'").update();
	}

	// ---- helpers --------------------------------------------------------------------------------------

	private void due(int number, LocalDate date) {
		jdbc.sql("UPDATE installments SET due_date = :d WHERE loan_id = :loan AND number = :n")
			.param("d", date).param("loan", loanId).param("n", number).update();
	}

	private List<String> kinds() {
		return jdbc.sql("SELECT kind FROM notifications WHERE loan_id = :loan ORDER BY id")
			.param("loan", loanId).query(String.class).list();
	}

	private List<Map<String, Object>> emailsTo(String address) {
		return jdbc.sql("SELECT * FROM emails WHERE to_address = :a ORDER BY id").param("a", address).query().listOfRows();
	}

	private String borrowerEmail() {
		return users.findById(borrower.userId()).orElseThrow().getEmail();
	}

	private static String token(String body, String path) {
		Matcher m = Pattern.compile(Pattern.quote(path) + "\\?token=([A-Za-z0-9_-]+)").matcher(body);
		assertThat(m.find()).as("link to " + path).isTrue();
		return m.group(1);
	}

	private void confirm(String body) throws Exception {
		mvc.perform(post("/api/v1/email/confirm").contentType(MediaType.APPLICATION_JSON)
			.header("X-Real-IP", UUID.randomUUID().toString())
			.content("{\"token\": \"" + token(body, "/confirm-email") + "\"}")).andExpect(status().isOk());
	}

	private MimeMessage lastSent() throws Exception {
		ArgumentCaptor<MimeMessagePreparator> sent = ArgumentCaptor.forClass(MimeMessagePreparator.class);
		verify(mail, org.mockito.Mockito.atLeastOnce()).send(sent.capture());
		MimeMessage message = new MimeMessage(jakarta.mail.Session.getInstance(new Properties()));
		sent.getValue().prepare(message);
		return message;
	}

	// ---- reminders and the Outbox ---------------------------------------------------------------------

	@Test
	void aPaymentIsRemindedThreeDaysAheadThenOnTheDayOnceEach() throws Exception {
		due(1, today.plusDays(3));
		reminders.remind(today);
		reminders.remind(today);
		assertThat(kinds()).containsExactly("PAYMENT_DUE_SOON");

		due(1, today);
		reminders.remind(today);
		reminders.remind(today);
		assertThat(kinds()).containsExactly("PAYMENT_DUE_SOON", "PAYMENT_DUE_TODAY");

		call(borrower, get("/api/v1/notifications")).andExpect(status().isOk())
			.andExpect(jsonPath("$.unread").value(2))
			.andExpect(jsonPath("$.items[0].title").value(org.hamcrest.Matchers.endsWith("is due today")))
			.andExpect(jsonPath("$.items[0].loanId").value(loanId));
		call(borrower, post("/api/v1/notifications/read")).andExpect(jsonPath("$.unread").value(0));
	}

	@Test
	void paidAndDistantInstallmentsAreNotReminded() throws Exception {
		due(1, today.plusDays(4));
		reminders.remind(today);
		assertThat(kinds()).isEmpty();

		due(1, today.plusDays(1));
		jdbc.sql("""
				UPDATE installments SET principal_paid = principal_due, interest_paid = interest_due, status = 'PAID',
				       paid_on = :d WHERE loan_id = :loan AND number = 1""").param("d", today).param("loan", loanId).update();
		reminders.remind(today);
		assertThat(kinds()).isEmpty();
	}

	@Test
	void daysPassedOverAreRemindedOnceEachAndOnlyEmailedIfNotYetPastDue() throws Exception {
		recipients.startAccount(users.findById(borrower.userId()).orElseThrow());
		confirm((String) emailsTo(borrowerEmail()).get(0).get("body"));
		due(1, today.plusDays(10));
		due(2, today.plusDays(32));
		reminders.remindPassed(today, today.plusDays(30));
		reminders.remindPassed(today, today.plusDays(30));

		assertThat(kinds()).containsExactly("PAYMENT_DUE_SOON", "PAYMENT_DUE_TODAY", "PAYMENT_DUE_SOON");
		assertThat(jdbc.sql("SELECT business_date FROM notifications WHERE loan_id = :loan ORDER BY id")
			.param("loan", loanId).query(LocalDate.class).list())
			.containsExactly(today.plusDays(7), today.plusDays(10), today.plusDays(29));
		// Payment 1's date is gone by the landing day; payment 2 is still ahead.
		assertThat(emailsTo(borrowerEmail())).filteredOn(e -> "REMINDER".equals(e.get("kind")))
			.singleElement()
			.satisfies(e -> assertThat((String) e.get("subject")).startsWith("Payment 2 of"));
	}

	@Test
	void theServicingRunSendsReminders(@Autowired dev.ikechi.lendflow.servicing.ServicingService servicing) {
		due(1, today.plusDays(2));
		servicing.run(today, dev.ikechi.lendflow.servicing.ServicingRun.Kind.MANUAL, null);
		assertThat(kinds()).containsExactly("PAYMENT_DUE_SOON");
	}

	// ---- registered accounts ----------------------------------------------------------------------------

	@Test
	void remindersAreEmailedOnlyAfterTheAddressIsConfirmed() throws Exception {
		recipients.startAccount(users.findById(borrower.userId()).orElseThrow());
		List<Map<String, Object>> queued = emailsTo(borrowerEmail());
		assertThat(queued).extracting(e -> e.get("kind")).containsExactly("CONFIRM");
		call(borrower, get("/api/v1/me/email")).andExpect(jsonPath("$.confirmed").value(false))
			.andExpect(jsonPath("$.email").value(borrowerEmail()));

		due(1, today.plusDays(2));
		reminders.remind(today);
		assertThat(emailsTo(borrowerEmail())).hasSize(1);

		confirm((String) queued.get(0).get("body"));
		call(borrower, get("/api/v1/me/email")).andExpect(jsonPath("$.remindersOn").value(true));

		due(2, today);
		reminders.remind(today);
		List<Map<String, Object>> after = emailsTo(borrowerEmail());
		assertThat(after).extracting(e -> e.get("kind")).containsExactly("CONFIRM", "REMINDER");
		assertThat((String) after.get(1).get("body")).contains("https://lendflow.test/app/loans/" + loanId)
			.contains("https://lendflow.test/unsubscribe?token=");

		assertThat(dispatcher.dispatch()).isEqualTo(2);
		MimeMessage sent = lastSent();
		assertThat(sent.getSubject()).startsWith("Payment 2 of $").endsWith("is due today");
		assertThat(sent.getHeader("List-Unsubscribe")[0]).startsWith("<https://lendflow.test/unsubscribe?token=");
		assertThat(emailsTo(borrowerEmail())).extracting(e -> e.get("status")).containsOnly("SENT");
	}

	@Test
	void aConfirmationLinkCanBeClickedTwiceAndUnsubscribeStopsReminders() throws Exception {
		recipients.startAccount(users.findById(borrower.userId()).orElseThrow());
		String body = (String) emailsTo(borrowerEmail()).get(0).get("body");
		confirm(body);
		confirm(body); // a second click still confirms
		mvc.perform(post("/api/v1/email/confirm").contentType(MediaType.APPLICATION_JSON)
			.content("{\"token\": \"not-a-real-token\"}")).andExpect(status().isBadRequest());

		due(1, today.plusDays(1));
		reminders.remind(today);
		String reminder = (String) emailsTo(borrowerEmail()).get(1).get("body");
		mvc.perform(post("/api/v1/email/unsubscribe").contentType(MediaType.APPLICATION_JSON)
			.content("{\"token\": \"" + token(reminder, "/unsubscribe") + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(org.hamcrest.Matchers.containsString("…@example.org")));

		// Already queued, so it is skipped at send time rather than delivered.
		dispatcher.dispatch();
		assertThat(emailsTo(borrowerEmail())).extracting(e -> e.get("status")).containsExactly("SENT", "SKIPPED");
		call(borrower, get("/api/v1/me/email")).andExpect(jsonPath("$.remindersOn").value(false));
		call(borrower, put("/api/v1/me/email/reminders"), "{\"enabled\": true}")
			.andExpect(jsonPath("$.remindersOn").value(true));
	}

	@Test
	void resendingTooSoonIsRefused() throws Exception {
		call(borrower, post("/api/v1/me/email/confirmation")).andExpect(status().isOk())
			.andExpect(jsonPath("$.confirmationSentAt").exists());
		call(borrower, post("/api/v1/me/email/confirmation")).andExpect(status().isTooManyRequests());
		assertThat(emailsTo(borrowerEmail())).hasSize(1);
	}

	@Test
	void aConfirmationThatNeverWentOutDoesNotMakeThemWait() throws Exception {
		call(borrower, post("/api/v1/me/email/confirmation")).andExpect(status().isOk());
		// Email was off, or the address was outside MAIL_ONLY_TO: the dispatcher skipped it.
		jdbc.sql("UPDATE emails SET status = 'SKIPPED' WHERE to_address = :a").param("a", borrowerEmail()).update();
		call(borrower, post("/api/v1/me/email/confirmation")).andExpect(status().isOk());
		// Mailjet refused it three times.
		jdbc.sql("UPDATE emails SET status = 'FAILED' WHERE to_address = :a AND status = 'PENDING'")
			.param("a", borrowerEmail()).update();
		call(borrower, post("/api/v1/me/email/confirmation")).andExpect(status().isOk());
		// This one is queued, so asking again straight away is refused as before.
		call(borrower, post("/api/v1/me/email/confirmation")).andExpect(status().isTooManyRequests());
		assertThat(emailsTo(borrowerEmail())).extracting(e -> e.get("status"))
			.containsExactly("SKIPPED", "FAILED", "PENDING");
	}

	// ---- demo visitors ------------------------------------------------------------------------------

	@Test
	void aDemoVisitorGetsOneConfirmationEmailAndNoAddressIsShown() throws Exception {
		Session demo = demo("BORROWER");
		String visitor = "visitor-" + UUID.randomUUID() + "@example.net";
		for (int i = 0; i < 2; i++) {
			call(demo, post("/api/v1/reminders/email").header("X-Real-IP", UUID.randomUUID().toString()),
					"{\"email\": \"" + visitor.toUpperCase() + "\"}").andExpect(status().isAccepted());
		}
		assertThat(emailsTo(visitor)).extracting(e -> e.get("kind")).containsExactly("CONFIRM");
		assertThat((String) emailsTo(visitor).get(0).get("body")).contains("daily reset");

		// Sent while email was off: the next sign-up sends a real one instead of waiting a day.
		jdbc.sql("UPDATE emails SET status = 'SKIPPED' WHERE to_address = :a").param("a", visitor).update();
		call(demo, post("/api/v1/reminders/email").header("X-Real-IP", UUID.randomUUID().toString()),
				"{\"email\": \"" + visitor + "\"}").andExpect(status().isAccepted());
		assertThat(emailsTo(visitor)).extracting(e -> e.get("status")).containsExactly("SKIPPED", "PENDING");
		call(demo, get("/api/v1/me/email")).andExpect(jsonPath("$.demo").value(true))
			.andExpect(jsonPath("$.email").doesNotExist());
	}

	@Test
	void onlyTheDemoBorrowerTakesVisitorAddresses() throws Exception {
		String body = "{\"email\": \"someone@example.net\"}";
		call(demo("LOAN_OFFICER"), post("/api/v1/reminders/email").header("X-Real-IP", UUID.randomUUID().toString()), body)
			.andExpect(status().isForbidden());
		call(borrower, post("/api/v1/reminders/email").header("X-Real-IP", UUID.randomUUID().toString()), body)
			.andExpect(status().isConflict());
		call(borrower, post("/api/v1/reminders/email").header("X-Real-IP", UUID.randomUUID().toString()),
				"{\"email\": \"not-an-address\"}").andExpect(status().isBadRequest());
	}

	// ---- sending ------------------------------------------------------------------------------------

	@Test
	void aFailedSendIsRetriedThenGivenUp() throws Exception {
		doThrow(new MailSendException("Mailjet said no")).when(mail).send(any(MimeMessagePreparator.class));
		recipients.startAccount(users.findById(borrower.userId()).orElseThrow());
		for (int i = 0; i < EmailDispatcher.MAX_ATTEMPTS; i++) {
			dispatcher.dispatch();
		}
		Map<String, Object> email = emailsTo(borrowerEmail()).get(0);
		assertThat(email.get("status")).isEqualTo("FAILED");
		assertThat(email.get("attempts")).isEqualTo(3);
		assertThat((String) email.get("last_error")).contains("Mailjet said no");
	}

	@Test
	void addressesOutsideOnlyToAreRecordedButNotSent(@Autowired MailSettings settings) {
		MailSettings limited = new MailSettings(settings.from(), List.of("ib.test@example.net"), settings.publicUrl());
		assertThat(limited.allows("IB.test@example.net")).isTrue();
		assertThat(limited.allows("someone@example.net")).isFalse();
		assertThat(settings.allows("anyone@example.net")).isTrue();
	}

}
