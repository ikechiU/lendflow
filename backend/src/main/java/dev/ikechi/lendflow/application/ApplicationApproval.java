package dev.ikechi.lendflow.application;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import dev.ikechi.lendflow.user.User;

/** One maker-checker decision. Unique per (application, approver) and per (application, level). */
@Entity
@Table(name = "application_approvals")
public class ApplicationApproval {

	public enum Decision {

		APPROVED,

		DECLINED

	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "application_id", nullable = false, updatable = false)
	private long applicationId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "approver_id", nullable = false, updatable = false)
	private User approver;

	@Column(name = "approver_level", nullable = false, updatable = false)
	private short level;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10, updatable = false)
	private Decision decision;

	@Column(length = 500, updatable = false)
	private String note;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ApplicationApproval() {
	}

	public ApplicationApproval(long applicationId, User approver, int level, Decision decision, String note,
			Instant createdAt) {
		this.applicationId = applicationId;
		this.approver = approver;
		this.level = (short) level;
		this.decision = decision;
		this.note = note;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public long getApplicationId() {
		return applicationId;
	}

	public User getApprover() {
		return approver;
	}

	public int getLevel() {
		return level;
	}

	public Decision getDecision() {
		return decision;
	}

	public String getNote() {
		return note;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
