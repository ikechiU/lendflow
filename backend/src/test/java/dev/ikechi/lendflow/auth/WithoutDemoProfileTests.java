package dev.ikechi.lendflow.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.ikechi.lendflow.TestcontainersConfiguration;
import dev.ikechi.lendflow.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;

/** Without the demo profile, demo-login does not exist and no demo accounts are created. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WithoutDemoProfileTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	UserRepository users;

	@Test
	void demoLoginIsNotMapped() throws Exception {
		mvc.perform(post("/api/v1/auth/demo-login").header("X-Real-IP", "192.0.2.50")
			.contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"ADMIN\"}"))
			.andExpect(status().isNotFound());
	}

	@Test
	void noDemoAccountsAreSeeded() {
		// Testcontainers gives this context its own empty database.
		assertThat(users.findByEmail("admin@example.com")).isEmpty();
	}

}
