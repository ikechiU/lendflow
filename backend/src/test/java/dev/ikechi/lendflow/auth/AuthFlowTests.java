package dev.ikechi.lendflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.TestcontainersConfiguration;
import dev.ikechi.lendflow.user.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class AuthFlowTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	UserRepository users;

	// ---- helpers ------------------------------------------------------------------------------

	/** A fresh client IP per call keeps rate-limit buckets from leaking between tests. */
	private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.header("X-Real-IP", UUID.randomUUID().toString())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body);
	}

	private static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.org";
	}

	private static String registration(String email) {
		return """
				{"email": "%s", "password": "correct horse battery", "fullName": "Jamie Rivera",
				 "website": "", "formElapsedMs": 8000}""".formatted(email);
	}

	private ResultActions register(String body) throws Exception {
		return mvc.perform(json(post("/api/v1/auth/register"), body));
	}

	private MvcResult demoLogin(String role) throws Exception {
		return mvc.perform(json(post("/api/v1/auth/demo-login"), "{\"role\": \"" + role + "\"}"))
			.andExpect(status().isOk())
			.andReturn();
	}

	private ResultActions refresh(Cookie cookie) throws Exception {
		return mvc.perform(post("/api/v1/auth/refresh").cookie(cookie));
	}

	private static String accessToken(MvcResult result) throws Exception {
		return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
	}

	private static Cookie refreshCookie(MvcResult result) {
		Cookie cookie = result.getResponse().getCookie(RefreshCookie.NAME);
		assertThat(cookie).as("refresh cookie").isNotNull();
		return new Cookie(cookie.getName(), cookie.getValue());
	}

	private ResultActions me(String token) throws Exception {
		return mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	// ---- sign-up ------------------------------------------------------------------------------

	@Test
	void registerCreatesABorrowerAndSignsThemIn() throws Exception {
		String email = uniqueEmail();
		MvcResult result = register(registration(email.toUpperCase()))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.tokenType").value("Bearer"))
			.andExpect(jsonPath("$.expiresIn").value(900))
			.andExpect(jsonPath("$.user.email").value(email))
			.andExpect(jsonPath("$.user.role").value("BORROWER"))
			.andExpect(jsonPath("$.user.approvalLimit").value(0.00))
			.andExpect(jsonPath("$.refreshToken").doesNotExist())
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
			.andReturn();

		String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertThat(setCookie).contains(RefreshCookie.NAME + "=", "HttpOnly", "Secure", "SameSite=Strict",
				"Path=/api/v1/auth", "Max-Age=604800");

		me(accessToken(result)).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
		assertThat(users.findByEmail(email).orElseThrow().getPasswordHash()).startsWith("$2a$12$");
	}

	@Test
	void registerTurnsAwayBots() throws Exception {
		register(registration(uniqueEmail()).replace("\"website\": \"\"", "\"website\": \"http://spam.example\""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.title").value("Sign-up rejected"));
		register(registration(uniqueEmail()).replace("8000", "900")).andExpect(status().isBadRequest());
		register(registration(uniqueEmail()).replace(", \"formElapsedMs\": 8000", "")).andExpect(status().isBadRequest());
	}

	@Test
	void registerValidatesFieldsAndRejectsDuplicates() throws Exception {
		register("""
				{"email": "not-an-email", "password": "short", "fullName": "", "formElapsedMs": 8000}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.email").exists())
			.andExpect(jsonPath("$.errors.password").exists())
			.andExpect(jsonPath("$.errors.fullName").exists());

		String email = uniqueEmail();
		register(registration(email)).andExpect(status().isCreated());
		register(registration(email)).andExpect(status().isConflict());
	}

	// ---- login --------------------------------------------------------------------------------

	@Test
	void loginChecksThePassword() throws Exception {
		String email = uniqueEmail();
		register(registration(email)).andExpect(status().isCreated());

		mvc.perform(json(post("/api/v1/auth/login"), "{\"email\": \"%s\", \"password\": \"wrong password!\"}".formatted(email)))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.detail").value("Email or password is incorrect."));
		mvc.perform(json(post("/api/v1/auth/login"), "{\"email\": \"nobody-%s\", \"password\": \"whatever123\"}".formatted(email)))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.detail").value("Email or password is incorrect."));
		mvc.perform(json(post("/api/v1/auth/login"), "{\"email\": \"%s\", \"password\": \"correct horse battery\"}".formatted(email)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.user.email").value(email));
	}

	@Test
	void demoAccountsCannotSignInWithAPassword() throws Exception {
		mvc.perform(json(post("/api/v1/auth/login"), "{\"email\": \"admin@example.com\", \"password\": \"anything-at-all\"}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void loginIsLimitedTo10PerMinutePerIp() throws Exception {
		String body = "{\"email\": \"nobody@example.org\", \"password\": \"whatever123\"}";
		for (int i = 0; i < 10; i++) {
			mvc.perform(post("/api/v1/auth/login").header("X-Real-IP", "198.51.100.10")
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
		}
		mvc.perform(post("/api/v1/auth/login").header("X-Real-IP", "198.51.100.10")
			.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isTooManyRequests());
	}

	// ---- demo logins --------------------------------------------------------------------------

	@Test
	void demoLoginSignsInAsEachRoleWithItsApprovalLimit() throws Exception {
		me(accessToken(demoLogin("BORROWER"))).andExpect(jsonPath("$.role").value("BORROWER"))
			.andExpect(jsonPath("$.email").value("borrower@example.com"));
		me(accessToken(demoLogin("LOAN_OFFICER"))).andExpect(jsonPath("$.role").value("LOAN_OFFICER"))
			.andExpect(jsonPath("$.approvalLimit").value(10000.00));
		me(accessToken(demoLogin("ADMIN"))).andExpect(jsonPath("$.role").value("ADMIN"))
			.andExpect(jsonPath("$.approvalLimit").value(100000.00));
	}

	@Test
	void demoLoginRejectsUnknownRoles() throws Exception {
		mvc.perform(json(post("/api/v1/auth/demo-login"), "{\"role\": \"SUPERUSER\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void demoAccountsAreFlaggedAndRegisteredUsersAreNot() throws Exception {
		me(accessToken(demoLogin("ADMIN"))).andExpect(jsonPath("$.demo").value(true));
		MvcResult registered = register(registration(uniqueEmail())).andExpect(status().isCreated()).andReturn();
		assertThat((Boolean) JsonPath.read(registered.getResponse().getContentAsString(), "$.user.demo")).isFalse();
	}

	// ---- demo role switch ---------------------------------------------------------------------

	private ResultActions switchRole(String token, String role, String ip) throws Exception {
		return mvc.perform(post("/api/v1/demo/switch").header("X-Real-IP", ip)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"role\": \"" + role + "\"}"));
	}

	@Test
	void demoAccountSwitchesRoleAndGetsANewSession() throws Exception {
		String token = accessToken(demoLogin("BORROWER"));
		MvcResult result = switchRole(token, "ADMIN", UUID.randomUUID().toString())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.user.role").value("ADMIN"))
			.andExpect(jsonPath("$.user.demo").value(true))
			.andReturn();
		refreshCookie(result);
		me(accessToken(result)).andExpect(jsonPath("$.email").value("admin@example.com"));
	}

	@Test
	void registeredUsersCannotSwitchIntoTheDemoAccounts() throws Exception {
		MvcResult registered = register(registration(uniqueEmail())).andExpect(status().isCreated()).andReturn();
		switchRole(accessToken(registered), "ADMIN", UUID.randomUUID().toString()).andExpect(status().isForbidden());
	}

	@Test
	void switchingNeedsASignedInUser() throws Exception {
		mvc.perform(json(post("/api/v1/demo/switch"), "{\"role\": \"ADMIN\"}")).andExpect(status().isUnauthorized());
	}

	@Test
	void switchingAllows60PerMinuteSeparatelyFromDemoLogins() throws Exception {
		String ip = "203.0.113.77";
		// Use up this IP's demo-login allowance first: switching must not share it.
		for (int i = 0; i < 10; i++) {
			mvc.perform(post("/api/v1/auth/demo-login").header("X-Real-IP", ip)
				.contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"BORROWER\"}")).andExpect(status().isOk());
		}
		String token = accessToken(demoLogin("BORROWER"));
		String[] roles = { "BORROWER", "LOAN_OFFICER", "ADMIN" };
		for (int i = 0; i < 60; i++) {
			switchRole(token, roles[i % 3], ip).andExpect(status().isOk());
		}
		switchRole(token, "ADMIN", ip).andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"));
	}

	// ---- refresh rotation ---------------------------------------------------------------------

	@Test
	void refreshRotatesTheCookieAndIssuesANewAccessToken() throws Exception {
		Cookie first = refreshCookie(demoLogin("BORROWER"));
		MvcResult refreshed = refresh(first).andExpect(status().isOk())
			.andExpect(jsonPath("$.user.role").value("BORROWER"))
			.andReturn();
		Cookie second = refreshCookie(refreshed);
		assertThat(second.getValue()).isNotEqualTo(first.getValue());
		me(accessToken(refreshed)).andExpect(status().isOk());
		refresh(second).andExpect(status().isOk());
	}

	@Test
	void reusingARotatedTokenRevokesTheWholeFamily() throws Exception {
		Cookie first = refreshCookie(demoLogin("LOAN_OFFICER"));
		Cookie second = refreshCookie(refresh(first).andExpect(status().isOk()).andReturn());

		// An attacker replays the old token: refused, and the cookie is cleared.
		MvcResult replay = refresh(first).andExpect(status().isUnauthorized()).andReturn();
		assertThat(replay.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");

		// The legitimate holder's newer token was revoked with the family.
		refresh(second).andExpect(status().isUnauthorized());
	}

	@Test
	void refreshWithoutOrWithAnUnknownCookieIs401() throws Exception {
		mvc.perform(post("/api/v1/auth/refresh")).andExpect(status().isUnauthorized());
		refresh(new Cookie(RefreshCookie.NAME, "made-up")).andExpect(status().isUnauthorized());
	}

	@Test
	void anExpiredAccessTokenDoesNotBlockRefresh() throws Exception {
		Cookie cookie = refreshCookie(demoLogin("ADMIN"));
		mvc.perform(post("/api/v1/auth/refresh").cookie(cookie).header(HttpHeaders.AUTHORIZATION, "Bearer garbage.token.here"))
			.andExpect(status().isOk());
	}

	// ---- logout -------------------------------------------------------------------------------

	@Test
	void logoutRevokesTheFamilyAndClearsTheCookie() throws Exception {
		Cookie cookie = refreshCookie(demoLogin("BORROWER"));
		MvcResult out = mvc.perform(post("/api/v1/auth/logout").cookie(cookie)).andExpect(status().isNoContent()).andReturn();
		assertThat(out.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains(RefreshCookie.NAME + "=", "Max-Age=0");
		refresh(cookie).andExpect(status().isUnauthorized());
	}

	// ---- access tokens ------------------------------------------------------------------------

	@Test
	void protectedEndpointsNeedAValidAccessToken() throws Exception {
		mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
		me("not-a-jwt").andExpect(status().isUnauthorized());

		String token = accessToken(demoLogin("BORROWER"));
		String[] parts = token.split("\\.");
		String tampered = parts[0] + "." + parts[1] + "." + new StringBuilder(parts[2]).reverse();
		me(tampered).andExpect(status().isUnauthorized());
	}

	@Test
	void aTokenForADeletedUserIs401() throws Exception {
		String email = uniqueEmail();
		String token = accessToken(register(registration(email)).andExpect(status().isCreated()).andReturn());
		me(token).andExpect(status().isOk());

		users.delete(users.findByEmail(email).orElseThrow());

		me(token).andExpect(status().isUnauthorized())
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
					org.hamcrest.Matchers.containsString(UserJwtAuthenticationConverter.USER_GONE)));
	}

}
