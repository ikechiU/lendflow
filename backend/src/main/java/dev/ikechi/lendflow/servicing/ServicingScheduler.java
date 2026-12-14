package dev.ikechi.lendflow.servicing;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs servicing shortly after midnight in the business time zone, and once at startup if today has
 * no completed run yet (the server was down or deploying at midnight). Turn off with
 * {@code app.servicing.enabled=false}.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.servicing.enabled", havingValue = "true", matchIfMissing = true)
public class ServicingScheduler {

	private final ServicingService service;

	public ServicingScheduler(ServicingService service) {
		this.service = service;
	}

	@Scheduled(cron = "${app.servicing.cron:0 5 0 * * *}", zone = "${app.business.timezone}")
	public void daily() {
		service.runScheduled();
	}

	@EventListener(ApplicationReadyEvent.class)
	public void catchUp() {
		service.runScheduled();
	}

}
