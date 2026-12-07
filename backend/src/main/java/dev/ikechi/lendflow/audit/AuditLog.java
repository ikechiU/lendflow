package dev.ikechi.lendflow.audit;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes audit rows inside the caller's transaction, so a rolled-back change leaves no trace. */
@Service
public class AuditLog {

	public static final String APPLICATION = "LOAN_APPLICATION";

	private final AuditEventRepository events;

	private final Clock clock;

	public AuditLog(AuditEventRepository events, Clock clock) {
		this.events = events;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void record(Long actorId, String entityType, long entityId, String action, Enum<?> from, Enum<?> to,
			String note) {
		events.save(new AuditEvent(actorId, entityType, entityId, action, (from == null) ? null : from.name(),
				(to == null) ? null : to.name(), note, clock.instant()));
	}

	@Transactional(readOnly = true)
	public List<AuditEvent> history(String entityType, long entityId) {
		return events.findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc(entityType, entityId);
	}

}
