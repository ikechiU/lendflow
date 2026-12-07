package dev.ikechi.lendflow.schedule;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import dev.ikechi.lendflow.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SchedulePreviewControllerTests {

	private static final String TEXTBOOK = """
			{"principal": 10000.00, "annualRatePercent": 12, "termCount": 12,
			 "frequency": "MONTHLY", "method": "REDUCING_BALANCE", "disbursementDate": "2027-01-15"}""";

	@Autowired
	MockMvc mvc;

	/** Each test uses its own client IP so rate-limit buckets don't leak between tests. */
	private ResultActions preview(String body) throws Exception {
		return preview(body, UUID.randomUUID().toString());
	}

	private ResultActions preview(String body, String ip) throws Exception {
		return mvc.perform(post("/api/v1/schedule/preview").header("X-Real-IP", ip)
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	@Test
	void pricesALoanWithoutLogin() throws Exception {
		preview(TEXTBOOK)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.currency").value("USD"))
			.andExpect(jsonPath("$.installmentAmount").value(888.49))
			.andExpect(jsonPath("$.totalInterest").value(661.86))
			.andExpect(jsonPath("$.fee").value(0.00))
			.andExpect(jsonPath("$.aprPercent").value(12.0001))
			.andExpect(jsonPath("$.aprExceedsCap").value(false))
			.andExpect(jsonPath("$.installments", hasSize(12)))
			.andExpect(jsonPath("$.installments[0].dueDate").value("2027-02-15"))
			.andExpect(jsonPath("$.installments[11].balanceAfter").value(0.00))
			.andExpect(header().string("X-RateLimit-Limit", "60"));
	}

	@Test
	void percentFeeIsGivenInPercentAndRaisesApr() throws Exception {
		preview("""
				{"principal": 15000.00, "annualRatePercent": 9.9, "termCount": 36, "frequency": "MONTHLY",
				 "method": "REDUCING_BALANCE", "fee": {"type": "PERCENT", "value": 3}, "disbursementDate": "2027-04-20"}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.fee").value(450.00))
			.andExpect(jsonPath("$.netDisbursed").value(14550.00))
			.andExpect(jsonPath("$.aprPercent").value(12.0051));
	}

	@Test
	void flagsAprAboveTheWarningCap() throws Exception {
		preview("""
				{"principal": 2500.00, "annualRatePercent": 18, "termCount": 20, "frequency": "WEEKLY",
				 "method": "FLAT", "fee": {"type": "FLAT", "value": 50}, "disbursementDate": "2027-06-07"}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.aprPercent").value(43.9224))
			.andExpect(jsonPath("$.aprCapPercent").value(35))
			.andExpect(jsonPath("$.aprExceedsCap").value(true));
	}

	@Test
	void disbursementDateDefaultsToTodaysBusinessDate() throws Exception {
		preview("""
				{"principal": 1000.00, "annualRatePercent": 10, "termCount": 3, "frequency": "MONTHLY", "method": "FLAT"}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.disbursementDate").isNotEmpty());
	}

	@Test
	void invalidFieldsReturn400ProblemWithFieldErrors() throws Exception {
		preview("""
				{"principal": 50.001, "annualRatePercent": 150, "termCount": 0, "method": "FLAT"}""")
			.andExpect(status().isBadRequest())
			.andExpect(header().string("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE))
			.andExpect(jsonPath("$.title").value("Invalid request"))
			.andExpect(jsonPath("$.errors.principal").exists())
			.andExpect(jsonPath("$.errors.annualRatePercent").exists())
			.andExpect(jsonPath("$.errors.termCount").exists())
			.andExpect(jsonPath("$.errors.frequency").exists());
	}

	@Test
	void unknownEnumValueReturns400() throws Exception {
		preview(TEXTBOOK.replace("REDUCING_BALANCE", "COMPOUND")).andExpect(status().isBadRequest());
	}

	@Test
	void loanRuleViolationsReturn422Problem() throws Exception {
		// Valid shape, but 361 monthly installments is over the 30-year limit.
		preview(TEXTBOOK.replace("\"termCount\": 12", "\"termCount\": 361"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detail").value("term must be between 1 and 360 monthly installments"));
		// Flat fee larger than the principal.
		preview(TEXTBOOK.replace("\"disbursementDate\"", "\"fee\": {\"type\": \"FLAT\", \"value\": 20000}, \"disbursementDate\""))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detail").value("fee must be less than the principal"));
	}

	@Test
	void allows60RequestsPerMinutePerIpThenReturns429() throws Exception {
		String ip = "203.0.113.7";
		for (int i = 0; i < 60; i++) {
			preview(TEXTBOOK, ip).andExpect(status().isOk());
		}
		preview(TEXTBOOK, ip)
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"))
			.andExpect(jsonPath("$.title").value("Rate limit exceeded"));
		// Another visitor is unaffected.
		preview(TEXTBOOK, "203.0.113.8").andExpect(status().isOk());
	}

}
