package vn.medischedule.system.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.system.domain.AuditLog;
import vn.medischedule.system.repository.AuditLogRepository;

/** Ghi nhật ký thao tác nhạy cảm (truy cập/xuất EMR, chuyển phòng...). */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository logs;
    private final ObjectMapper json;

    @Transactional
    public void log(Long userId, String action, String entity, Long entityId, Object detail) {
        AuditLog entry = new AuditLog();
        entry.setUserId(userId);
        entry.setAction(action);
        entry.setEntity(entity);
        entry.setEntityId(entityId);
        if (detail != null) {
            try {
                entry.setDetail(json.writeValueAsString(detail));
            } catch (JsonProcessingException e) {
                log.warn("Không serialize được audit detail cho {}: {}", action, e.getMessage());
            }
        }
        logs.save(entry);
    }
}
