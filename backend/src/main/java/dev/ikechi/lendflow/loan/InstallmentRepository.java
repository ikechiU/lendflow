package dev.ikechi.lendflow.loan;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InstallmentRepository extends JpaRepository<Installment, Long> {

	List<Installment> findByLoanIdOrderByNumberAsc(long loanId);

	@Query("""
			select i from Installment i
			where i.loanId in :loanIds and i.status <> dev.ikechi.lendflow.loan.InstallmentStatus.PAID
			order by i.loanId, i.number
			""")
	List<Installment> findUnpaidForLoans(@Param("loanIds") Collection<Long> loanIds);

}
