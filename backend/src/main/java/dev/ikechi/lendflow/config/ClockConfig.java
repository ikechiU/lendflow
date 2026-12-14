package dev.ikechi.lendflow.config;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import dev.ikechi.lendflow.domain.finance.BusinessClock;
import dev.ikechi.lendflow.timemachine.TimeMachine;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AppProperties.class)
public class ClockConfig {

	@Bean
	Clock systemClock() {
		return Clock.systemUTC();
	}

	/**
	 * Today's date in the business time zone, plus the time machine's offset (always 0 outside the
	 * demo). Timestamps such as created_at keep using the real {@link Clock}.
	 */
	@Bean
	BusinessClock businessClock(Clock clock, AppProperties properties, TimeMachine timeMachine) {
		ZoneId zone = properties.business().timezone();
		return new BusinessClock() {
			@Override
			public LocalDate today() {
				return LocalDate.now(clock.withZone(zone)).plusDays(timeMachine.offsetDays());
			}

			@Override
			public ZoneId zone() {
				return zone;
			}
		};
	}

}
