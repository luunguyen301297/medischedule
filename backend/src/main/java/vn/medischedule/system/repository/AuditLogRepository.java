package vn.medischedule.system.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.system.domain.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
