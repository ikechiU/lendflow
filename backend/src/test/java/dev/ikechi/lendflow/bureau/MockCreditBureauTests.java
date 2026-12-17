package dev.ikechi.lendflow.bureau;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import dev.ikechi.lendflow.bureau.CreditBureauClient.Inquiry;
import dev.ikechi.lendflow.domain.credit.CreditReport;
import dev.ikechi.lendflow.domain.credit.CreditReport.Band;
import org.junit.jupiter.api.Test;

class MockCreditBureauTests {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 17);

	private final MockCreditBureau bureau = new MockCreditBureau();

	private CreditReport pull(String email) {
		return bureau.pull(new Inquiry("Someone", email, DAY));
	}

	@Test
	void theSamePersonAlwaysGetsTheSameFile() {
		assertThat(pull("New.Person@example.org ")).isEqualTo(pull("new.person@example.org"));
		CreditReport later = bureau.pull(new Inquiry("Someone", "new.person@example.org", DAY.plusDays(31)));
		assertThat(later.tradelines()).isEqualTo(pull("new.person@example.org").tradelines());
		assertThat(later.reference()).isNotEqualTo(pull("new.person@example.org").reference());
	}

	@Test
	void theDemoBorrowersEachShowSomethingDifferent() {
		assertThat(pull("borrower@example.com").monthlyDebt()).isEqualByComparingTo("350.00");
		assertThat(pull("riley.thompson@example.com").band()).isEqualTo(Band.EXCELLENT);
		assertThat(pull("drew.patel@example.com").band()).isEqualTo(Band.FAIR);
		assertThat(pull("avery.nguyen@example.com").monthlyDebt()).isEqualByComparingTo("730.00");
		assertThat(pull("casey.martin@example.com").monthlyDebt()).isEqualByComparingTo("600.00");
		CreditReport sydney = pull("sydney.clarke@example.com");
		assertThat(sydney.band()).isEqualTo(Band.POOR);
		assertThat(sydney.inCollection()).isEqualTo(1);
	}

	@Test
	void inventedFilesCoverEveryBandAndPeopleWithNoFile() {
		List<CreditReport> many = IntStream.range(0, 400).mapToObj(n -> pull("person" + n + "@example.org")).toList();
		assertThat(many).extracting(CreditReport::band).contains(Band.values());
		assertThat(many).allSatisfy(r -> assertThat(r.score() == null).isEqualTo(r.tradelines().isEmpty()));
	}

}
