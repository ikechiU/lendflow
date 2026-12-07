package dev.ikechi.lendflow.application;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import dev.ikechi.lendflow.domain.application.ApplicationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, Long> {

	@EntityGraph(attributePaths = { "borrower", "product" })
	@Query("select a from LoanApplication a where a.id = :id")
	Optional<LoanApplication> findDetailed(@Param("id") long id);

	/** Locks the row so two officers deciding at once are serialized. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from LoanApplication a join fetch a.borrower join fetch a.product where a.id = :id")
	Optional<LoanApplication> findForDecision(@Param("id") long id);

	@EntityGraph(attributePaths = { "borrower", "product" })
	Page<LoanApplication> findByBorrowerId(long borrowerId, Pageable pageable);

	@EntityGraph(attributePaths = { "borrower", "product" })
	Page<LoanApplication> findByBorrowerIdAndStatusIn(long borrowerId, Collection<ApplicationStatus> statuses,
			Pageable pageable);

	@EntityGraph(attributePaths = { "borrower", "product" })
	Page<LoanApplication> findByStatusIn(Collection<ApplicationStatus> statuses, Pageable pageable);

	Optional<LoanApplication> findFirstByBorrowerEmailAndStatusOrderByIdAsc(String email, ApplicationStatus status);

	long countByBorrowerIdAndStatusIn(long borrowerId, Collection<ApplicationStatus> statuses);

	@Query("select a.status as status, count(a) as count from LoanApplication a where a.status <> dev.ikechi.lendflow.domain.application.ApplicationStatus.DRAFT group by a.status")
	List<StatusCount> countByStatus();

	interface StatusCount {

		ApplicationStatus getStatus();

		long getCount();

	}

}
