package dev.ikechi.lendflow.servicing;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServicingRunRepository extends JpaRepository<ServicingRun, Long> {

	List<ServicingRun> findTop10ByOrderByIdDesc();

	boolean existsByBusinessDateAndStatus(LocalDate businessDate, ServicingRun.Status status);

	/** True while a run that is not yet stale is going. */
	boolean existsByStatusAndStartedAtAfter(ServicingRun.Status status, Instant startedAfter);

	/** Marks runs that never finished (the process stopped mid-run) as failed, so a new run can start. */
	@Modifying
	@Query("""
			update ServicingRun r set r.status = dev.ikechi.lendflow.servicing.ServicingRun.Status.FAILED,
			r.finishedAt = :now where r.status = dev.ikechi.lendflow.servicing.ServicingRun.Status.RUNNING
			and r.startedAt < :startedBefore
			""")
	int failStale(@Param("startedBefore") Instant startedBefore, @Param("now") Instant now);

}
