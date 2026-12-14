package dev.ikechi.lendflow.payment;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CheckoutSessionRepository extends JpaRepository<CheckoutSession, Long> {

	Optional<CheckoutSession> findByStripeSessionId(String stripeSessionId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from CheckoutSession c where c.stripeSessionId = :id")
	Optional<CheckoutSession> findForUpdate(@Param("id") String stripeSessionId);

	List<CheckoutSession> findByInstallmentIdOrderByAttemptDesc(long installmentId);

}
