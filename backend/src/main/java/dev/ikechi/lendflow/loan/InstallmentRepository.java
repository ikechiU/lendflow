package dev.ikechi.lendflow.loan;

import java.time.LocalDate;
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

	/**
	 * Active loans with an unpaid installment past its due date that is not yet marked overdue or has
	 * not had its late fee considered: the loans a servicing run for {@code businessDate} may change.
	 */
	@Query("""
			select distinct i.loanId from Installment i, Loan l
			where l.id = i.loanId and l.status = dev.ikechi.lendflow.loan.LoanStatus.ACTIVE
			and i.status <> dev.ikechi.lendflow.loan.InstallmentStatus.PAID and i.dueDate < :businessDate
			and (i.status = dev.ikechi.lendflow.loan.InstallmentStatus.DUE or i.penaltyAppliedAt is null)
			order by i.loanId
			""")
	List<Long> findLoansToService(@Param("businessDate") LocalDate businessDate);

}
