package dev.ikechi.lendflow.loan;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RepaymentRepository extends JpaRepository<Repayment, Long> {

	List<Repayment> findByLoanIdOrderByCreatedAtDescIdDesc(long loanId);

}
