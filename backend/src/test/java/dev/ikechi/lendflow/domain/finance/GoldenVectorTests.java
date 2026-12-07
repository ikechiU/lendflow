package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the engine against shared/finance/golden-vectors.json. The expected values were produced by an
 * independent reference implementation and checked against published amortization tables.
 */
class GoldenVectorTests {

	static Stream<Arguments> vectors() throws Exception {
		try (InputStream in = GoldenVectorTests.class.getResourceAsStream("/golden-vectors.json")) {
			assertThat(in).as("golden-vectors.json on the test classpath").isNotNull();
			JsonNode root = JsonMapper.builder().build().readTree(in);
			return root.get("schedules").valueStream()
				.map(v -> Arguments.argumentSet(v.get("name").asString(), v));
		}
	}

	@ParameterizedTest
	@MethodSource("vectors")
	void matchesGoldenVector(JsonNode vector) {
		LoanQuote quote = LoanQuote.of(terms(vector.get("input")));
		RepaymentSchedule schedule = quote.schedule();
		CostOfBorrowing cost = quote.cost();
		JsonNode expected = vector.get("expected");

		assertThat(schedule.installments()).hasSize(vector.get("input").get("termCount").asInt());
		assertMoney(schedule.installmentAmount(), expected, "installmentAmount");
		assertMoney(schedule.installments().getLast().amount(), expected, "lastInstallmentAmount");
		assertMoney(schedule.totalInterest(), expected, "totalInterest");
		assertMoney(schedule.totalOfPayments(), expected, "totalOfPayments");
		assertMoney(cost.fee(), expected, "fee");
		assertMoney(cost.netDisbursed(), expected, "netDisbursed");
		assertMoney(cost.financeCharge(), expected, "financeCharge");
		assertThat(cost.apr()).as("apr").isEqualTo(new BigDecimal(expected.get("apr").asString()));

		for (JsonNode row : expected.get("installments")) {
			Installment actual = schedule.installments().get(row.get("number").asInt() - 1);
			String at = "installment " + actual.number() + " ";
			assertThat(actual.dueDate()).as(at + "dueDate").isEqualTo(LocalDate.parse(row.get("dueDate").asString()));
			assertMoney(actual.principal(), row, "principal", at);
			assertMoney(actual.interest(), row, "interest", at);
			assertMoney(actual.amount(), row, "amount", at);
			assertMoney(actual.balanceAfter(), row, "balanceAfter", at);
		}
	}

	static LoanTerms terms(JsonNode in) {
		JsonNode fee = in.get("fee");
		return new LoanTerms(
				new BigDecimal(in.get("principal").asString()),
				new BigDecimal(in.get("annualRate").asString()),
				in.get("termCount").asInt(),
				Frequency.valueOf(in.get("frequency").asString()),
				InterestMethod.valueOf(in.get("method").asString()),
				fee == null ? null : new OriginationFee(FeeType.valueOf(fee.get("type").asString()),
						new BigDecimal(fee.get("value").asString())),
				LocalDate.parse(in.get("disbursementDate").asString()));
	}

	private static void assertMoney(BigDecimal actual, JsonNode node, String field) {
		assertMoney(actual, node, field, "");
	}

	private static void assertMoney(BigDecimal actual, JsonNode node, String field, String prefix) {
		// Exact match including scale: money is always two decimal places.
		assertThat(actual).as(prefix + field).isEqualTo(new BigDecimal(node.get(field).asString()));
	}


}
