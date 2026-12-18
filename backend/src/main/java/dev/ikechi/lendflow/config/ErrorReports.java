package dev.ikechi.lendflow.config;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

import io.sentry.Breadcrumb;
import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions.BeforeSendCallback;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;

/**
 * The last step before an error report leaves for Sentry (only when {@code SENTRY_DSN} is set). Keeps
 * what is needed to find the bug and drops what could identify a person: query strings (staff search by
 * name and email), headers, cookies, bodies and email addresses in messages. Each error is sent once, up to
 * an hourly limit.
 */
@Component
public class ErrorReports implements BeforeSendCallback {

	private static final Pattern EMAIL = Pattern.compile("[\\w.+%-]+@[\\w-]+(?:\\.[\\w-]+)+");

	/** An outage fails every request and scheduled job; a few reports tell the story without using up the quota. */
	static final int MAX_PER_HOUR = 30;

	private final Clock clock;

	/** Root causes already reported. Tomcat logs the cause of an error that was just reported in full. */
	private final Map<Throwable, Boolean> reported = new WeakHashMap<>();

	private long hour;

	private int sentThisHour;

	public ErrorReports(Clock clock) {
		this.clock = clock;
	}

	/** @return the cleaned report, or null to send nothing */
	@Override
	public SentryEvent execute(SentryEvent event, Hint hint) {
		// Someone without access is the rules working, not a fault.
		if (event.getThrowable() instanceof AccessDeniedException
				|| event.getThrowable() instanceof AuthenticationException) {
			return null;
		}
		if (!worthSending(event.getThrowable())) {
			return null;
		}
		event.setUser(null);
		if (event.getRequest() != null) {
			event.setRequest(methodAndPath(event.getRequest()));
		}
		if (event.getMessage() != null) {
			event.setMessage(withoutEmails(event.getMessage()));
		}
		List<SentryException> exceptions = event.getExceptions();
		if (exceptions != null) {
			exceptions.forEach(e -> e.setValue(withoutEmails(e.getValue())));
		}
		List<Breadcrumb> breadcrumbs = event.getBreadcrumbs();
		if (breadcrumbs != null) {
			// Recent log lines keep their text; request breadcrumbs carry nothing the request doesn't.
			event.setBreadcrumbs(breadcrumbs.stream().filter(b -> b.getMessage() != null).map(b -> {
				Breadcrumb line = new Breadcrumb(b.getTimestamp());
				line.setLevel(b.getLevel());
				line.setCategory(b.getCategory());
				line.setMessage(withoutEmails(b.getMessage()));
				return line;
			}).toList());
		}
		return event;
	}

	private synchronized boolean worthSending(Throwable error) {
		if (error != null && reported.put(rootCause(error), true) != null) {
			return false;
		}
		long now = clock.millis() / Duration.ofHours(1).toMillis();
		if (now != hour) {
			hour = now;
			sentThisHour = 0;
		}
		return ++sentThisHour <= MAX_PER_HOUR;
	}

	private static Throwable rootCause(Throwable error) {
		Throwable root = NestedExceptionUtils.getRootCause(error);
		return root == null ? error : root;
	}

	private static Request methodAndPath(Request full) {
		Request request = new Request();
		request.setMethod(full.getMethod());
		String url = full.getUrl();
		request.setUrl(url == null ? null : url.split("[?#]", 2)[0]);
		return request;
	}

	private static Message withoutEmails(Message full) {
		Message message = new Message();
		// The template groups repeats of the same log line; its parameters could hold anything.
		message.setMessage(withoutEmails(full.getMessage()));
		message.setFormatted(withoutEmails(full.getFormatted()));
		return message;
	}

	private static String withoutEmails(String text) {
		return text == null ? null : EMAIL.matcher(text).replaceAll("[email]");
	}

}
