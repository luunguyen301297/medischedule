package vn.medischedule.booking.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.medischedule.booking.domain.Appointment;
import vn.medischedule.booking.dto.DoctorQueueDtos.QueueDisplayEntry;
import vn.medischedule.booking.dto.DoctorQueueDtos.QueueDisplaySnapshot;
import vn.medischedule.booking.repository.AppointmentRepository;
import vn.medischedule.booking.repository.AppointmentRepository.QueueDisplayRowView;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Màn hình gọi số công khai (/queue-display): đọc dữ liệu chờ/đang gọi hôm nay và stream SSE. */
@Service
@RequiredArgsConstructor
public class QueueDisplayService {

    static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final AppointmentRepository appointments;
    private final QueueEventHub hub;
    Clock clock = Clock.system(CLINIC_ZONE);

    @Transactional(readOnly = true)
    public QueueDisplaySnapshot snapshot(Long specialtyId, Long roomId) {
        LocalDate today = LocalDate.now(clock);
        long sp = specialtyId == null ? 0L : specialtyId;
        long rm = roomId == null ? 0L : roomId;

        List<QueueDisplayRowView> rows = appointments.findQueueDisplayRows(today, sp, rm);
        List<QueueDisplayEntry> calling = new ArrayList<>();
        List<QueueDisplayEntry> waiting = new ArrayList<>();
        for (QueueDisplayRowView r : rows) {
            QueueDisplayEntry entry = new QueueDisplayEntry(
                    r.getAppointmentId(), r.getQueueNumber(), r.getPatientName(), r.getPatientCode(),
                    r.getStatus(), r.getCallCount() == null ? 0 : r.getCallCount(),
                    r.getLastCalledAt() == null ? null : r.getLastCalledAt().atZone(CLINIC_ZONE).toOffsetDateTime(),
                    r.getRoomId(), r.getRoomName(), r.getSpecialtyId(), r.getSpecialtyName(), r.getDoctorName());
            if (Appointment.Status.IN_PROGRESS.name().equals(r.getStatus())) {
                calling.add(entry);
            } else {
                waiting.add(entry);
            }
        }
        QueueDisplayEntry latestCalled = rows.stream()
                .filter(r -> r.getLastCalledAt() != null)
                .max(Comparator.comparing(QueueDisplayRowView::getLastCalledAt))
                .map(r -> new QueueDisplayEntry(
                        r.getAppointmentId(), r.getQueueNumber(), r.getPatientName(), r.getPatientCode(),
                        r.getStatus(), r.getCallCount() == null ? 0 : r.getCallCount(),
                        r.getLastCalledAt().atZone(CLINIC_ZONE).toOffsetDateTime(),
                        r.getRoomId(), r.getRoomName(), r.getSpecialtyId(), r.getSpecialtyName(), r.getDoctorName()))
                .orElse(calling.isEmpty() ? null : calling.get(0));

        return new QueueDisplaySnapshot(OffsetDateTime.now(clock), latestCalled, calling, waiting);
    }

    public SseEmitter subscribe(String ip) {
        return hub.subscribe(ip);
    }
}
