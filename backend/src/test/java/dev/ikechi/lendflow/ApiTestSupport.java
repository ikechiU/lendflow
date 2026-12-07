package dev.ikechi.lendflow;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.lendflow.auth.AccessTokenService;
import dev.ikechi.lendflow.user.Role;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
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

/** Shared setup for API tests: the demo profile, Postgres, and helpers for signed-in requests. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
public abstract class ApiTestSupport {

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected UserRepository users;

	@Autowired
	private AccessTokenService tokens;

	@Autowired
	private Clock clock;

	/** A signed-in user: their id and access token. */
	public record Session(long userId, String token) {
	}

	/** Creates a user of any role and limit, signed in. Unique per call, so tests never share state. */
	protected Session newUser(Role role, String approvalLimit) {
		User user = users.save(new User("t-" + UUID.randomUUID() + "@example.org", null, "Test " + role,
				role, new BigDecimal(approvalLimit), clock.instant()));
		return new Session(user.getId(), tokens.issue(user).value());
	}

	protected Session newBorrower() {
		return newUser(Role.BORROWER, "0");
	}

	protected Session demo(String role) throws Exception {
		MvcResult result = mvc
			.perform(post("/api/v1/auth/demo-login").header("X-Real-IP", UUID.randomUUID().toString())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"role\": \"" + role + "\"}"))
			.andExpect(status().isOk())
			.andReturn();
		String body = result.getResponse().getContentAsString();
		Number id = JsonPath.read(body, "$.user.id");
		return new Session(id.longValue(), JsonPath.read(body, "$.accessToken"));
	}

	protected ResultActions call(Session session, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + session.token()));
	}

	protected ResultActions call(Session session, MockHttpServletRequestBuilder request, String json)
			throws Exception {
		return call(session, request.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	protected static long id(ResultActions result) throws Exception {
		Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
		return id.longValue();
	}

}
