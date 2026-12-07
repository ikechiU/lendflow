package dev.ikechi.lendflow.auth;

import java.time.Instant;
import java.util.UUID;

import dev.ikechi.lendflow.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** SHA-256 of the token, hex. The token itself is never stored. */
	@Column(name = "token_hash", nullable = false, length = 64)
	private String tokenHash;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "family_id", nullable = false)
	private UUID familyId;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected RefreshToken() {
	}

	RefreshToken(String tokenHash, User user, UUID familyId, Instant createdAt, Instant expiresAt) {
		this.tokenHash = tokenHash;
		this.user = user;
		this.familyId = familyId;
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	public User getUser() {
		return user;
	}

	public UUID getFamilyId() {
		return familyId;
	}

	public boolean isRevoked() {
		return revokedAt != null;
	}

	public boolean isExpired(Instant now) {
		return !now.isBefore(expiresAt);
	}

	void revoke(Instant now) {
		this.revokedAt = now;
	}

}
