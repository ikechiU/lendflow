package dev.ikechi.lendflow.config;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import dev.ikechi.lendflow.domain.finance.BusinessClock;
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
	 * Today's date in the business time zone. The time machine replaces this with a clock that adds
	 * the stored offset_days; until then it is the real date.
	 */
	@Bean
	BusinessClock businessClock(Clock clock, AppProperties properties) {
		ZoneId zone = properties.business().timezone();
		return new BusinessClock() {
			@Override
			public LocalDate today() {
				return LocalDate.now(clock.withZone(zone));
			}

			@Override
			public ZoneId zone() {
				return zone;
			}
		};
	}

}
