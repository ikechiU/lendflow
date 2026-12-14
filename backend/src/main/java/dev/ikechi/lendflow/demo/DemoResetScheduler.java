package dev.ikechi.lendflow.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Resets the demo once a day: 10:00 UTC (11:00 GMT+1) by default. Turn off with
 * {@code app.demo.reset.enabled=false}.
 */
@Component
@Profile("demo")
@EnableScheduling
@ConditionalOnProperty(name = "app.demo.reset.enabled", havingValue = "true", matchIfMissing = true)
public class DemoResetScheduler {

	private static final Logger log = LoggerFactory.getLogger(DemoResetScheduler.class);

	private final DemoService demo;

	public DemoResetScheduler(DemoService demo) {
		this.demo = demo;
	}

	@Scheduled(cron = "${app.demo.reset.cron:0 0 10 * * *}", zone = "${app.demo.reset.zone:UTC}")
	public void daily() {
		try {
			demo.reset(DemoService.ResetReason.SCHEDULED);
		}
		catch (RuntimeException ex) {
			// Busy or servicing running: the next day's reset (or an admin) catches up.
			log.warn("Scheduled demo reset skipped: {}", ex.getMessage());
		}
	}

}
