package dev.ikechi.lendflow.domain.finance;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The only source of "today" for business rules. The demo's time machine moves this
 * clock forward; nothing in the domain may read the system clock directly.
 */
public interface BusinessClock {

	/** Today's business date in the business time zone, including any time-machine offset. */
	LocalDate today();

	/** The business time zone (default America/Toronto). */
	ZoneId zone();

	/** A clock that always returns the same date. For tests and previews. */
	static BusinessClock fixed(LocalDate date, ZoneId zone) {
		return new BusinessClock() {
			@Override
			public LocalDate today() {
				return date;
			}

			@Override
			public ZoneId zone() {
				return zone;
			}
		};
	}

}
