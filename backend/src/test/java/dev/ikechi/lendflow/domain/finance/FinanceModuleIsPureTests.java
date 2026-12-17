package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** The money math and application rules must stay plain Java (ArchUnit takes over this check in v1.1). */
class FinanceModuleIsPureTests {

	private static final List<Path> SOURCES = List.of(Path.of("src/main/java/dev/ikechi/lendflow/domain/finance"),
			Path.of("src/main/java/dev/ikechi/lendflow/domain/application"),
			Path.of("src/main/java/dev/ikechi/lendflow/domain/credit"));

	private static final List<String> FORBIDDEN = List.of("import org.springframework", "import jakarta.persistence",
			"import org.hibernate", "import java.sql", "LocalDate.now(", "Instant.now(", "System.currentTimeMillis(",
			"Clock.system");

	@Test
	void hasNoFrameworkDatabaseOrSystemClockDependencies() throws IOException {
		for (Path root : SOURCES) {
			try (Stream<Path> files = Files.walk(root)) {
				List<Path> sources = files.filter(p -> p.toString().endsWith(".java")).toList();
				assertThat(sources).as(root.toString()).isNotEmpty();
				for (Path file : sources) {
					String code = Files.readString(file);
					for (String forbidden : FORBIDDEN) {
						assertThat(code).as(file.getFileName() + " must not use " + forbidden).doesNotContain(forbidden);
					}
				}
			}
		}
	}

}
