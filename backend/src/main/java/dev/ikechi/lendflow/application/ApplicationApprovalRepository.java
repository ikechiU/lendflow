package dev.ikechi.lendflow.application;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApplicationApprovalRepository extends JpaRepository<ApplicationApproval, Long> {

	@EntityGraph(attributePaths = "approver")
	List<ApplicationApproval> findByApplicationIdOrderByLevelAsc(long applicationId);

}
