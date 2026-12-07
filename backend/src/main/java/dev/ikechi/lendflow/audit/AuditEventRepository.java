package dev.ikechi.lendflow.audit;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

	List<AuditEvent> findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc(String entityType, long entityId);

}
