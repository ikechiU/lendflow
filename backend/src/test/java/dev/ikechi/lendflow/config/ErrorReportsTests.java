package dev.ikechi.lendflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.user.Role;
import io.sentry.Hint;
import io.sentry.ITransportFactory;
import io.sentry.SentryEnvelope;
import io.sentry.SentryEnvelopeItem;
import io.sentry.SentryEvent;
import io.sentry.SentryItemType;
import io.sentry.transport.ITransport;
import io.sentry.transport.RateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** What is sent to Sentry, read from the bytes that would leave the server. */
@TestPropertySource(properties = { "sentry.dsn=https://key@localhost/1", "app.servicing.enabled=false" })
@DirtiesContext
class ErrorReportsTests extends ApiTestSupport {

	@Autowired
	Sent sent;

	@BeforeEach
	void forgetEarlierReports() {
		sent.reports.clear();
	}

	@Test
	void anUnexpectedErrorIsReportedOnceWithoutPersonalData() throws Exception {
		Session officer = newUser(Role.LOAN_OFFICER, "10000");

		assertThatThrownBy(() -> call(officer,
				get("/api/v1/broken").queryParam("q", "searched-name").header("X-Real-IP", "203.0.113.7")))
			.hasRootCauseMessage("No ledger for jordan@example.com");

		assertThat(sent.reports).singleElement().satisfies(report -> {
			assertThat(report).contains("IllegalStateException", "No ledger for [email]", "/api/v1/broken",
					"ErrorReportsTests");
			assertThat(report).doesNotContain("jordan@example.com", "searched-name", "203.0.113.7", officer.token());
		});
	}

	@Test
	void aServerErrorSpringAnswersItselfIsReportedToo() throws Exception {
		call(newBorrower(), get("/api/v1/unwritable")).andExpect(status().isInternalServerError());

		assertThat(sent.reports).singleElement().asString().contains("HttpMessageNotWritableException");
	}

	@Test
	void loggedErrorsAreReported() {
		// Servicing carries on past a loan that fails and only logs it.
		LoggerFactory.getLogger("dev.ikechi.lendflow.servicing.Example")
			.error("Servicing loan {} failed", 42, new IllegalStateException("broken schedule"));

		assertThat(sent.reports).singleElement().asString().contains("Servicing loan 42 failed", "broken schedule");
	}

	@Test
	void anErrorReportedInFullIsNotReportedAgainByItsCause() {
		// Tomcat logs only the root cause of a request that failed.
		var cause = new IllegalArgumentException("connect timed out");
		LoggerFactory.getLogger("request").error("Failed", new IllegalStateException("no connection", cause));
		LoggerFactory.getLogger("tomcat").error("Servlet.service() threw exception", cause);

		assertThat(sent.reports).singleElement().asString().contains("no connection");
	}

	@Test
	void anOutageDoesNotUseUpTheQuota() {
		Instant noon = Instant.parse("2026-03-02T12:00:00Z");
		AtomicReference<Instant> now = new AtomicReference<>(noon);
		Clock clock = mock(Clock.class);
		when(clock.millis()).thenAnswer(call -> now.get().toEpochMilli());
		ErrorReports reports = new ErrorReports(clock);

		assertThat(sentOf(100, reports)).isEqualTo(ErrorReports.MAX_PER_HOUR);
		now.set(noon.plus(Duration.ofHours(1)));
		assertThat(sentOf(5, reports)).isEqualTo(5);
	}

	private static long sentOf(int errors, ErrorReports reports) {
		return IntStream.range(0, errors)
			.filter(i -> reports.execute(new SentryEvent(new IllegalStateException("down")), new Hint()) != null)
			.count();
	}

	@Test
	void everydayRefusalsAreNotReported() throws Exception {
		Session borrower = newBorrower();
		call(borrower, get("/api/v1/dashboard")).andExpect(status().isForbidden());
		call(borrower, get("/api/v1/loans/999999999")).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());

		assertThat(sent.reports).isEmpty();
	}

	/** Stands in for the network. */
	static class Sent implements ITransport {

		final List<String> reports = new CopyOnWriteArrayList<>();

		@Override
		public void send(SentryEnvelope envelope, Hint hint) throws IOException {
			for (var item : envelope.getItems()) {
				if (item.getHeader().getType() == SentryItemType.Event) {
					reports.add(new String(dataOf(item), StandardCharsets.UTF_8));
				}
			}
		}

		private static byte[] dataOf(SentryEnvelopeItem item) throws IOException {
			try {
				return item.getData();
			}
			catch (Exception ex) {
				throw new IOException(ex);
			}
		}

		@Override
		public void flush(long timeoutMillis) {
		}

		@Override
		public RateLimiter getRateLimiter() {
			return null;
		}

		@Override
		public void close(boolean isRestarting) {
		}

		@Override
		public void close() {
		}

	}

	@TestConfiguration
	static class Config {

		@Bean
		Sent sent() {
			return new Sent();
		}

		@Bean
		ITransportFactory transportFactory(Sent sent) {
			return (options, request) -> sent;
		}

		@Bean
		BrokenController brokenController() {
			return new BrokenController();
		}

	}

	@RestController
	static class BrokenController {

		@GetMapping("/api/v1/broken")
		String broken() {
			throw new IllegalStateException("No ledger for jordan@example.com");
		}

		@GetMapping("/api/v1/unwritable")
		String unwritable() {
			throw new HttpMessageNotWritableException("No converter for this type");
		}

	}

}
