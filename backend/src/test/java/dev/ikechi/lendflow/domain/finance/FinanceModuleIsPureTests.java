package dev.ikechi.lendflow.domain.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** The money math must stay plain Java (ArchUnit takes over this check in v1.1). */
class FinanceModuleIsPureTests {

	private static final Path SOURCES = Path.of("src/main/java/dev/ikechi/lendflow/domain/finance");

	private static final List<String> FORBIDDEN = List.of("import org.springframework", "import jakarta.persistence",
			"import org.hibernate", "import java.sql", "LocalDate.now(", "Instant.now(", "System.currentTimeMillis(",
			"Clock.system");

	@Test
	void hasNoFrameworkDatabaseOrSystemClockDependencies() throws IOException {
		try (Stream<Path> files = Files.walk(SOURCES)) {
			List<Path> sources = files.filter(p -> p.toString().endsWith(".java")).toList();
			assertThat(sources).isNotEmpty();
			for (Path file : sources) {
				String code = Files.readString(file);
				for (String forbidden : FORBIDDEN) {
					assertThat(code).as(file.getFileName() + " must not use " + forbidden).doesNotContain(forbidden);
				}
			}
		}
	}

}
