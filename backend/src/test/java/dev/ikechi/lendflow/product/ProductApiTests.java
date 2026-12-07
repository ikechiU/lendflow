package dev.ikechi.lendflow.product;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import dev.ikechi.lendflow.ApiTestSupport;
import dev.ikechi.lendflow.user.Role;
import org.junit.jupiter.api.Test;

class ProductApiTests extends ApiTestSupport {

	static String code() {
		return "T_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
	}

	static String product(String code, String min, String max, boolean active, Long version) {
		return """
				{"code": "%s", "name": "Test loan", "description": "For tests",
				 "minAmount": %s, "maxAmount": %s, "minTerm": 6, "maxTerm": 36,
				 "frequency": "MONTHLY", "interestMethod": "REDUCING_BALANCE", "annualRatePercent": 10.5,
				 "fee": {"type": "PERCENT", "value": 1}, "graceDays": 3, "lateFeePercent": 5,
				 "active": %s, "version": %s}""".formatted(code, min, max, active, version);
	}

	@Test
	void adminCreatesAProductWithItsWorstCaseApr() throws Exception {
		Session admin = newUser(Role.ADMIN, "100000");
		String code = code();
		call(admin, post("/api/v1/products"), product(code, "1000.00", "20000.00", true, null))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.code").value(code))
			.andExpect(jsonPath("$.annualRatePercent").value(10.5))
			.andExpect(jsonPath("$.fee.value").value(1))
			.andExpect(jsonPath("$.version").value(0))
			.andExpect(jsonPath("$.maxAprPercent").isNumber())
			.andExpect(jsonPath("$.aprWarning").value(false));
	}

	@Test
	void onlyAdminsWriteProducts() throws Exception {
		call(newBorrower(), post("/api/v1/products"), product(code(), "1000.00", "2000.00", true, null))
			.andExpect(status().isForbidden());
		call(newUser(Role.LOAN_OFFICER, "10000"), post("/api/v1/products"),
				product(code(), "1000.00", "2000.00", true, null))
			.andExpect(status().isForbidden());
	}

	@Test
	void rejectsRangesThatDoNotMakeSenseAndDuplicateCodes() throws Exception {
		Session admin = newUser(Role.ADMIN, "100000");
		call(admin, post("/api/v1/products"), product(code(), "5000.00", "1000.00", true, null))
			.andExpect(status().isUnprocessableContent());
		String code = code();
		call(admin, post("/api/v1/products"), product(code, "1000.00", "2000.00", true, null))
			.andExpect(status().isCreated());
		call(admin, post("/api/v1/products"), product(code, "1000.00", "2000.00", true, null))
			.andExpect(status().isConflict());
		call(admin, post("/api/v1/products"), product("lower case", "1000.00", "2000.00", true, null))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.code").exists());
	}

	@Test
	void updatesNeedTheCurrentVersion() throws Exception {
		Session admin = newUser(Role.ADMIN, "100000");
		String code = code();
		long id = id(call(admin, post("/api/v1/products"), product(code, "1000.00", "2000.00", true, null)));
		call(admin, put("/api/v1/products/" + id), product(code, "1000.00", "3000.00", true, 0L))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.maxAmount").value(3000.00))
			.andExpect(jsonPath("$.version").value(1));
		call(admin, put("/api/v1/products/" + id), product(code, "1000.00", "4000.00", true, 0L))
			.andExpect(status().isConflict());
		call(admin, put("/api/v1/products/" + id), product(code(), "1000.00", "4000.00", true, 1L))
			.andExpect(status().isUnprocessableContent());
	}

	@Test
	void inactiveProductsAreHiddenFromEveryoneButAdmins() throws Exception {
		Session admin = newUser(Role.ADMIN, "100000");
		String code = code();
		long id = id(call(admin, post("/api/v1/products"), product(code, "1000.00", "2000.00", false, null)));
		Session borrower = newBorrower();
		call(borrower, get("/api/v1/products?includeInactive=true"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].code", not(hasItem(code))))
			.andExpect(jsonPath("$[*].code", hasItem("PERSONAL")));
		call(borrower, get("/api/v1/products/" + id)).andExpect(status().isNotFound());
		call(admin, get("/api/v1/products?includeInactive=true"))
			.andExpect(jsonPath("$[*].code", hasItem(code)));
		call(borrower, post("/api/v1/applications"), "{\"productId\": " + id + "}")
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.errors.productId").exists());
	}

	@Test
	void productsNeedASignedInUser() throws Exception {
		mvc.perform(get("/api/v1/products")).andExpect(status().isUnauthorized());
	}

}
