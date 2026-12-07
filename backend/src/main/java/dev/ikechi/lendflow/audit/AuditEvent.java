package dev.ikechi.lendflow.audit;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One append-only audit row: who did what to which record, and the status change it caused. */
@Entity
@Table(name = "audit_events")
public class AuditEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "actor_id", updatable = false)
	private Long actorId;

	@Column(name = "entity_type", nullable = false, length = 30, updatable = false)
	private String entityType;

	@Column(name = "entity_id", nullable = false, updatable = false)
	private long entityId;

	@Column(nullable = false, length = 40, updatable = false)
	private String action;

	@Column(name = "from_status", length = 30, updatable = false)
	private String fromStatus;

	@Column(name = "to_status", length = 30, updatable = false)
	private String toStatus;

	@Column(length = 500, updatable = false)
	private String note;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected AuditEvent() {
	}

	public AuditEvent(Long actorId, String entityType, long entityId, String action, String fromStatus,
			String toStatus, String note, Instant createdAt) {
		this.actorId = actorId;
		this.entityType = entityType;
		this.entityId = entityId;
		this.action = action;
		this.fromStatus = fromStatus;
		this.toStatus = toStatus;
		this.note = note;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public Long getActorId() {
		return actorId;
	}

	public String getEntityType() {
		return entityType;
	}

	public long getEntityId() {
		return entityId;
	}

	public String getAction() {
		return action;
	}

	public String getFromStatus() {
		return fromStatus;
	}

	public String getToStatus() {
		return toStatus;
	}

	public String getNote() {
		return note;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
