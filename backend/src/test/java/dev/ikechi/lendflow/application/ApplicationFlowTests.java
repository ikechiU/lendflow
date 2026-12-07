package dev.ikechi.lendflow.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.product.LoanProductRepository;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ApplicationFlowTests extends ApiTestSupport {

	@Autowired
	LoanProductRepository products;

	long personal;

	@BeforeEach
	void findSeededProduct() {
		personal = products.findAll().stream().filter(p -> p.getCode().equals("PERSONAL")).findFirst().orElseThrow()
			.getId();
	}

	String draft(String amount, Integer term) {
		return """
				{"productId": %d, "amount": %s, "termCount": %s, "purpose": "Consolidate cards",
				 "employmentStatus": "EMPLOYED", "monthlyIncome": 6000.00, "monthlyDebtPayments": 400.00,
				 "housingPayment": 1500.00}""".formatted(personal, amount, term);
	}

	/** A borrower's submitted application for the given amount; returns its id. */
	long submitted(Session borrower, String amount) throws Exception {
		long id = id(call(borrower, post("/api/v1/applications"), draft(amount, 24)).andExpect(status().isCreated()));
		call(borrower, post("/api/v1/applications/" + id + "/submit")).andExpect(status().isOk());
		return id;
	}

	// ---- borrower ---------------------------------------------------------------------------------

	@Test
	void aBorrowerSavesADraftSeesThePriceAndSubmits() throws Exception {
		Session borrower = newBorrower();
		long id = id(call(borrower, post("/api/v1/applications"), "{\"productId\": " + personal + "}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.quote").doesNotExist())
			.andExpect(jsonPath("$.missingFields", hasItems("amount", "termCount", "monthlyIncome")))
			.andExpect(jsonPath("$.actions.canEdit").value(true))
			.andExpect(jsonPath("$.actions.canSubmit").value(false)));

		call(borrower, put("/api/v1/applications/" + id), draft("8000.00", 24))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.missingFields", hasSize(0)))
			.andExpect(jsonPath("$.quote.installments", hasSize(24)))
			.andExpect(jsonPath("$.quote.fee").value(160.00))
			.andExpect(jsonPath("$.dti.band").isString())
			.andExpect(jsonPath("$.actions.canSubmit").value(true));

		call(borrower, post("/api/v1/applications/" + id + "/submit"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SUBMITTED"))
			.andExpect(jsonPath("$.submittedAt").isString())
			.andExpect(jsonPath("$.product.annualRatePercent").value(12.99))
			.andExpect(jsonPath("$.timeline[*].action", contains("CREATED", "SUBMITTED")))
			.andExpect(jsonPath("$.actions.canEdit").value(false))
			.andExpect(jsonPath("$.actions.canWithdraw").value(true));

		call(borrower, put("/api/v1/applications/" + id), draft("9000.00", 24)).andExpect(status().isConflict());
	}

	@Test
	void anIncompleteOrOutOfRangeDraftCannotBeSubmitted() throws Exception {
		Session borrower = newBorrower();
		long id = id(call(borrower, post("/api/v1/applications"), "{\"productId\": " + personal + "}"));
		call(borrower, post("/api/v1/applications/" + id + "/submit"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.errors.amount").value("required"))
			.andExpect(jsonPath("$.errors.monthlyIncome").value("required"));

		call(borrower, put("/api/v1/applications/" + id), draft("50000.00", 24)).andExpect(status().isOk());
		call(borrower, post("/api/v1/applications/" + id + "/submit"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.errors.amount").value("must be between 1000.00 and 35000.00"));
	}

	@Test
	void submissionSnapshotsTheProductTerms() throws Exception {
		Session admin = newUser(Role.ADMIN, "100000");
		String code = "SNAP_" + System.nanoTime() % 100000;
		String body = """
				{"code": "%s", "name": "Snapshot", "minAmount": 1000, "maxAmount": 9000, "minTerm": 6, "maxTerm": 24,
				 "frequency": "MONTHLY", "interestMethod": "REDUCING_BALANCE", "annualRatePercent": %s,
				 "graceDays": 3, "lateFeePercent": 5, "active": true, "version": %s}""";
		long productId = id(call(admin, post("/api/v1/products"), body.formatted(code, "10", "null")));
		Session borrower = newBorrower();
		long id = id(call(borrower, post("/api/v1/applications"), draft("5000.00", 12).replace(
				"\"productId\": " + personal, "\"productId\": " + productId)));
		call(borrower, post("/api/v1/applications/" + id + "/submit")).andExpect(status().isOk());

		call(admin, put("/api/v1/products/" + productId), body.formatted(code, "20", "0")).andExpect(status().isOk());
		call(borrower, get("/api/v1/applications/" + id))
			.andExpect(jsonPath("$.product.annualRatePercent").value(10))
			.andExpect(jsonPath("$.quote.installmentAmount").value(439.58));
	}

	@Test
	void borrowersOnlySeeTheirOwnAndStaffNeverSeeDrafts() throws Exception {
		Session owner = newBorrower();
		Session other = newBorrower();
		Session officer = newUser(Role.LOAN_OFFICER, "10000");
		long draftId = id(call(owner, post("/api/v1/applications"), draft("5000.00", 12)));

		call(other, get("/api/v1/applications/" + draftId)).andExpect(status().isNotFound());
		call(other, put("/api/v1/applications/" + draftId), draft("5000.00", 12)).andExpect(status().isNotFound());
		call(other, post("/api/v1/applications/" + draftId + "/withdraw")).andExpect(status().isNotFound());
		call(officer, get("/api/v1/applications/" + draftId)).andExpect(status().isNotFound());

		long submittedId = submitted(owner, "5000.00");
		call(officer, get("/api/v1/applications/" + submittedId))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.actions.canApprove").value(true))
			.andExpect(jsonPath("$.actions.approveOutcome").value("APPROVED"));

		call(other, get("/api/v1/applications"))
			.andExpect(jsonPath("$.totalItems").value(0));
		call(owner, get("/api/v1/applications"))
			.andExpect(jsonPath("$.items[*].id", hasItems((int) draftId, (int) submittedId)));
		call(officer, get("/api/v1/applications?size=100"))
			.andExpect(jsonPath("$.items[*].status", everyItem(not("DRAFT"))))
			.andExpect(jsonPath("$.items[*].id", not(hasItem((int) draftId))));
		call(officer, get("/api/v1/applications?status=DRAFT")).andExpect(jsonPath("$.totalItems").value(0));
	}

	@Test
	void rolesAreEnforced() throws Exception {
		Session borrower = newBorrower();
		long id = submitted(borrower, "5000.00");
		call(borrower, post("/api/v1/applications/" + id + "/approve"), "{}").andExpect(status().isForbidden());
		call(borrower, get("/api/v1/applications/counts")).andExpect(status().isForbidden());
		call(newUser(Role.LOAN_OFFICER, "10000"), post("/api/v1/applications"), draft("5000.00", 12))
			.andExpect(status().isForbidden());
		mvc.perform(get("/api/v1/applications")).andExpect(status().isUnauthorized());
	}

	// ---- maker-checker ----------------------------------------------------------------------------

	@Test
	void withinTheLimitOneApprovalIsFinal() throws Exception {
		long id = submitted(newBorrower(), "9500.00");
		Session officer = newUser(Role.LOAN_OFFICER, "10000");
		call(officer, post("/api/v1/applications/" + id + "/approve"), "{\"note\": \"Looks good\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.decidedAt").isString())
			.andExpect(jsonPath("$.approvals", hasSize(1)))
			.andExpect(jsonPath("$.approvals[0].level").value(1))
			.andExpect(jsonPath("$.approvals[0].note").value("Looks good"))
			.andExpect(jsonPath("$.timeline[2].action").value("APPROVED"));
		call(newUser(Role.ADMIN, "100000"), post("/api/v1/applications/" + id + "/approve"), "{}")
			.andExpect(status().isConflict());
	}

	@Test
	void aboveTheLimitASecondDifferentApproverWithEnoughLimitIsNeeded() throws Exception {
		Session borrower = newBorrower();
		long id = submitted(borrower, "18000.00");
		Session officer = newUser(Role.LOAN_OFFICER, "10000");
		Session junior = newUser(Role.LOAN_OFFICER, "5000");
		Session admin = newUser(Role.ADMIN, "100000");

		call(officer, get("/api/v1/applications/" + id))
			.andExpect(jsonPath("$.actions.approveOutcome").value("PENDING_SECOND_APPROVAL"));
		call(officer, post("/api/v1/applications/" + id + "/approve"), "{}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PENDING_SECOND_APPROVAL"))
			.andExpect(jsonPath("$.decidedAt").doesNotExist());

		call(officer, get("/api/v1/applications/" + id))
			.andExpect(jsonPath("$.actions.canApprove").value(false))
			.andExpect(jsonPath("$.actions.canDecline").value(false))
			.andExpect(jsonPath("$.actions.blockedReason").isString());
		call(officer, post("/api/v1/applications/" + id + "/approve"), "{}")
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.reason").value("SAME_APPROVER"));
		call(officer, post("/api/v1/applications/" + id + "/decline"), "{\"note\": \"changed my mind\"}")
			.andExpect(status().isForbidden());
		call(junior, post("/api/v1/applications/" + id + "/approve"), "{}")
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.reason").value("LIMIT_TOO_LOW"));

		call(admin, post("/api/v1/applications/" + id + "/approve"), "{\"note\": \"Second approval\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"))
			.andExpect(jsonPath("$.approvals[*].level", contains(1, 2)))
			.andExpect(jsonPath("$.timeline[*].action", contains("CREATED", "SUBMITTED", "FIRST_APPROVAL",
					"SECOND_APPROVAL")));
	}

	@Test
	void declineNeedsANoteAndIsFinal() throws Exception {
		Session borrower = newBorrower();
		long id = submitted(borrower, "5000.00");
		Session officer = newUser(Role.LOAN_OFFICER, "10000");
		call(officer, post("/api/v1/applications/" + id + "/decline"), "{\"note\": \" \"}")
			.andExpect(status().isBadRequest());
		call(officer, post("/api/v1/applications/" + id + "/decline"), "{\"note\": \"DTI too high\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DECLINED"))
			.andExpect(jsonPath("$.timeline[2].note").value("DTI too high"));
		call(borrower, post("/api/v1/applications/" + id + "/withdraw")).andExpect(status().isConflict());
	}

	@Test
	void aBorrowerCanWithdrawUntilADecision() throws Exception {
		Session borrower = newBorrower();
		long id = submitted(borrower, "5000.00");
		call(borrower, post("/api/v1/applications/" + id + "/withdraw"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WITHDRAWN"));
		call(newUser(Role.ADMIN, "100000"), post("/api/v1/applications/" + id + "/approve"), "{}")
			.andExpect(status().isConflict());
	}

	@Test
	void concurrentApprovalsProduceExactlyOneDecision() throws Exception {
		long id = submitted(newBorrower(), "5000.00");
		List<Session> admins = List.of(newUser(Role.ADMIN, "100000"), newUser(Role.ADMIN, "100000"),
				newUser(Role.ADMIN, "100000"));
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(admins.size());
		try {
			List<Future<Integer>> results = new ArrayList<>();
			for (Session admin : admins) {
				Callable<Integer> approve = () -> {
					start.await();
					return call(admin, post("/api/v1/applications/" + id + "/approve"), "{}").andReturn()
						.getResponse()
						.getStatus();
				};
				results.add(pool.submit(approve));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> result : results) {
				statuses.add(result.get());
			}
			assertThat(statuses).containsOnlyOnce(200).filteredOn(s -> s != 200).containsOnly(409);
		}
		finally {
			pool.shutdownNow();
		}
		String body = call(admins.getFirst(), get("/api/v1/applications/" + id)).andReturn()
			.getResponse()
			.getContentAsString();
		List<Object> approvals = JsonPath.read(body, "$.approvals");
		assertThat(approvals).hasSize(1);
	}

	// ---- demo seed --------------------------------------------------------------------------------

	@Test
	void theDemoQueueShowsTheMakerCheckerFlowStraightAway() throws Exception {
		Session officer = demo("LOAN_OFFICER");
		call(officer, get("/api/v1/applications/counts"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.status == 'PENDING_SECOND_APPROVAL')].count", everyItem(org.hamcrest.Matchers.greaterThanOrEqualTo(1))));
		call(officer, get("/api/v1/applications?status=SUBMITTED&size=100"))
			.andExpect(jsonPath("$.items[?(@.amount > 10000)]", not(org.hamcrest.Matchers.empty())));
		call(demo("BORROWER"), get("/api/v1/applications"))
			.andExpect(jsonPath("$.totalItems", org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
	}

}
