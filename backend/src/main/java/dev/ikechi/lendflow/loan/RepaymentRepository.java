package dev.ikechi.lendflow.loan;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RepaymentRepository extends JpaRepository<Repayment, Long> {

	List<Repayment> findByLoanIdOrderByCreatedAtDescIdDesc(long loanId);

	Optional<Repayment> findByStripePaymentIntentId(String paymentIntentId);

}
