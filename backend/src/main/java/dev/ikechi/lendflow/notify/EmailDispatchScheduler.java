package dev.ikechi.lendflow.notify;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends queued emails every few seconds. Disable with {@code app.mail.dispatch.enabled=false}. */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "app.mail.dispatch.enabled", havingValue = "true", matchIfMissing = true)
class EmailDispatchScheduler {

	private final EmailDispatcher dispatcher;

	EmailDispatchScheduler(EmailDispatcher dispatcher) {
		this.dispatcher = dispatcher;
	}

	@Scheduled(initialDelayString = "${app.mail.dispatch.delay:PT10S}", fixedDelayString = "${app.mail.dispatch.delay:PT10S}")
	void tick() {
		dispatcher.dispatch();
	}

}
