package dev.ikechi.lendflow;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

import java.time.Clock;
import java.util.Set;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import dev.ikechi.lendflow.bureau.CreditBureauClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.repository.Repository;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.RestController;

/** Structure the code must keep, checked on the compiled classes. */
class ArchitectureTests {

	private static final JavaClasses CODE = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("dev.ikechi.lendflow");

	/** {@code now()} without a clock, and the other ways to read the machine's time. */
	private static final DescribedPredicate<JavaMethodCall> READS_THE_SYSTEM_CLOCK = describe(
			"read the system clock", call -> {
				AccessTarget.MethodCallTarget target = call.getTarget();
				String owner = target.getOwner().getName();
				boolean nowWithoutClock = owner.startsWith("java.time.") && target.getName().equals("now")
						&& target.getRawParameterTypes().stream().noneMatch(t -> t.isEquivalentTo(Clock.class));
				boolean systemClock = owner.equals(Clock.class.getName()) && target.getName().startsWith("system");
				return nowWithoutClock || systemClock
						|| (owner.equals("java.lang.System") && target.getName().equals("currentTimeMillis"));
			});

	@Test
	void theDomainIsPlainJava() {
		classes().that().resideInAPackage("..lendflow.domain..")
			.should().onlyDependOnClassesThat().resideInAnyPackage("java.lang..", "java.math..", "java.time..",
					"java.util..", "dev.ikechi.lendflow.domain..")
			.because("the money math must be testable without Spring, a database or the web")
			.check(CODE);
	}

	@Test
	void theMoneyMathKnowsNothingAboutApplicationsOrCredit() {
		noClasses().that().resideInAPackage("..domain.finance..")
			.should().dependOnClassesThat().resideInAnyPackage("..domain.application..", "..domain.credit..")
			.check(CODE);
	}

	@Test
	void controllersNeverTouchTheDatabase() {
		noClasses().that().areAnnotatedWith(RestController.class)
			.should().dependOnClassesThat(assignableTo(Repository.class).or(assignableTo(JdbcClient.class))
				.or(assignableTo(JdbcOperations.class))
				.or(describe("are annotated @Repository",
						c -> c.isAnnotatedWith(org.springframework.stereotype.Repository.class))))
			.because("rules and transactions live in services")
			.check(CODE);
	}

	@Test
	void onlyTheClockConfigurationReadsTheSystemClock() {
		noClasses().that().doNotHaveFullyQualifiedName("dev.ikechi.lendflow.config.ClockConfig")
			.should().callMethodWhere(READS_THE_SYSTEM_CLOCK)
			.because("the time machine only works if every date comes from the injected clocks")
			.check(CODE);
	}

	@Test
	void theBureauIsOnlyUsedThroughItsInterface() {
		noClasses().that().resideOutsideOfPackage("..bureau..")
			.should().dependOnClassesThat(assignableTo(CreditBureauClient.class)
				.and(describe("are implementations", c -> !c.isInterface())))
			.because("a real bureau must be able to replace the mock")
			.check(CODE);
	}

	@Test
	void dependenciesAreInjectedThroughConstructors() {
		noFields().should().beAnnotatedWith(Autowired.class).check(CODE);
	}

	@Test
	void theRulesAreLookingAtRealCode() {
		// A typo in a package name would make every rule above pass on nothing.
		for (String name : Set.of("domain.finance.Money", "domain.application.MakerChecker", "domain.credit.CreditReport",
				"config.ClockConfig", "bureau.MockCreditBureau")) {
			CODE.get("dev.ikechi.lendflow." + name);
		}
	}

}
