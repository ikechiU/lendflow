package dev.ikechi.lendflow.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

@Configuration
@EnableConfigurationProperties(MailSettings.class)
class NotifyConfig {

	private static final Logger log = LoggerFactory.getLogger(NotifyConfig.class);

	private final EmailDispatcher dispatcher;

	private final MailSettings settings;

	NotifyConfig(EmailDispatcher dispatcher, MailSettings settings) {
		this.dispatcher = dispatcher;
		this.settings = settings;
	}

	/** Says whether reminders will be emailed, without printing keys or addresses. */
	@EventListener(ApplicationReadyEvent.class)
	void report() {
		if (!dispatcher.configured()) {
			log.info("Email off: reminders go to the in-app Outbox only (set MAIL_FROM and the Mailjet keys to send)");
		}
		else if (!settings.onlyTo().isEmpty()) {
			log.info("Email on, limited to {} address(es) in MAIL_ONLY_TO", settings.onlyTo().size());
		}
		else {
			log.info("Email on: confirmed addresses get reminders");
		}
	}

}
