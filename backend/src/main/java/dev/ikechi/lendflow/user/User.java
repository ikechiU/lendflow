package dev.ikechi.lendflow.user;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 254)
	private String email;

	/** BCrypt hash, or null for users who cannot sign in with a password (demo users). */
	@Column(name = "password_hash", length = 100)
	private String passwordHash;

	@Column(name = "full_name", nullable = false, length = 120)
	private String fullName;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Role role;

	/** Largest amount this user may approve alone (maker-checker). */
	@Column(name = "approval_limit", nullable = false, precision = 19, scale = 2)
	private BigDecimal approvalLimit = BigDecimal.ZERO.setScale(2);

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected User() {
	}

	public User(String email, String passwordHash, String fullName, Role role, BigDecimal approvalLimit,
			Instant createdAt) {
		this.email = normalizeEmail(email);
		this.passwordHash = passwordHash;
		this.fullName = fullName;
		this.role = role;
		this.approvalLimit = approvalLimit.setScale(2);
		this.createdAt = createdAt;
	}

	public static String normalizeEmail(String email) {
		return email.trim().toLowerCase(java.util.Locale.ROOT);
	}

	public Long getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public String getFullName() {
		return fullName;
	}

	public Role getRole() {
		return role;
	}

	public BigDecimal getApprovalLimit() {
		return approvalLimit;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void update(String fullName, Role role, BigDecimal approvalLimit) {
		this.fullName = fullName;
		this.role = role;
		this.approvalLimit = approvalLimit.setScale(2);
	}

}
