package dev.ikechi.lendflow.notify;

import java.util.List;
import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Email settings under {@code app.mail}. The SMTP connection itself is {@code spring.mail.*} (Mailjet).
 *
 * @param from      sender, for example {@code LendFlow <reminders@ikechi.dev>}; must be a sender Mailjet
 *                  has verified. Blank turns email off: everything still reaches the in-app Outbox.
 * @param onlyTo    when not empty, email goes only to these addresses; the rest are recorded as SKIPPED.
 *                  A safety net for local and test runs.
 * @param publicUrl base of every link in an email
 */
@ConfigurationProperties("app.mail")
public record MailSettings(String from, @DefaultValue List<String> onlyTo,
		@DefaultValue("https://lendflow.ikechi.dev") String publicUrl) {

	public boolean hasSender() {
		return from != null && !from.isBlank();
	}

	public boolean allows(String address) {
		List<String> allowed = onlyTo.stream().map(String::trim).filter(a -> !a.isEmpty()).toList();
		return allowed.isEmpty() || allowed.stream().anyMatch(a -> a.equalsIgnoreCase(address.toLowerCase(Locale.ROOT)));
	}

	public String link(String path) {
		return publicUrl.replaceAll("/+$", "") + path;
	}

}
