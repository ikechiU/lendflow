package dev.ikechi.lendflow.loan;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoanRepository extends JpaRepository<Loan, Long> {

	@EntityGraph(attributePaths = { "borrower", "product" })
	@Query("select l from Loan l where l.id = :id")
	Optional<Loan> findDetailed(@Param("id") long id);

	/** Locks the loan so repayments on it are applied one at a time. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select l from Loan l join fetch l.borrower join fetch l.product where l.id = :id")
	Optional<Loan> findForUpdate(@Param("id") long id);

	@Query("select l.id from Loan l where l.applicationId = :applicationId")
	Optional<Long> findIdByApplicationId(@Param("applicationId") long applicationId);

	/**
	 * Loans in the given statuses, optionally one borrower's, optionally only those whose oldest
	 * unpaid installment fell due on or before {@code dueOnOrBefore} (that is, DPD ≥ n), and only
	 * those whose borrower's name contains {@code name} (empty for everyone).
	 */
	@EntityGraph(attributePaths = { "borrower", "product" })
	@Query("""
			select l from Loan l
			where l.status in :statuses
			  and (:borrowerId is null or l.borrower.id = :borrowerId)
			  and locate(lower(:name), lower(l.borrower.fullName)) > 0
			  and (cast(:dueOnOrBefore as LocalDate) is null or exists (
			      select 1 from Installment i
			      where i.loanId = l.id
			        and i.status <> dev.ikechi.lendflow.loan.InstallmentStatus.PAID
			        and i.dueDate <= :dueOnOrBefore))
			""")
	Page<Loan> search(@Param("statuses") Collection<LoanStatus> statuses, @Param("borrowerId") Long borrowerId,
			@Param("dueOnOrBefore") LocalDate dueOnOrBefore, @Param("name") String name, Pageable pageable);

}
