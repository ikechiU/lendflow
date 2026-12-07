package dev.ikechi.lendflow.web.idempotency;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A used Idempotency-Key: the request it came with (as a hash) and the resource it produced. */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKey {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
	private String idempotencyKey;

	@Column(name = "user_id", nullable = false, updatable = false)
	private long userId;

	@Column(name = "request_hash", nullable = false, length = 64, updatable = false)
	private String requestHash;

	@Column(name = "response_status", nullable = false, updatable = false)
	private int responseStatus;

	@Column(name = "resource_id", nullable = false, updatable = false)
	private long resourceId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected IdempotencyKey() {
	}

	public IdempotencyKey(String key, long userId, String requestHash, int responseStatus, long resourceId,
			Instant createdAt) {
		this.idempotencyKey = key;
		this.userId = userId;
		this.requestHash = requestHash;
		this.responseStatus = responseStatus;
		this.resourceId = resourceId;
		this.createdAt = createdAt;
	}

	public String getRequestHash() {
		return requestHash;
	}

	public int getResponseStatus() {
		return responseStatus;
	}

	public long getResourceId() {
		return resourceId;
	}

}
