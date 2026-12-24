package vn.medischedule.pharmacy.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.pharmacy.domain.Drug;
import vn.medischedule.pharmacy.domain.Prescription;
import vn.medischedule.pharmacy.domain.PrescriptionItem;
import vn.medischedule.pharmacy.dto.PharmacyDtos.PrescriptionLine;
import vn.medischedule.pharmacy.dto.PharmacyDtos.PrescriptionView;
import vn.medischedule.pharmacy.repository.PrescriptionRepository;

import java.time.ZoneId;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Đơn thuốc. Hiện chỉ có phần đọc cho hồ sơ khám của bệnh nhân (module emr gọi). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PrescriptionService {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final PrescriptionRepository prescriptions;

    /** Đơn đã ký / đã phát của lượt khám; chưa kê hoặc còn nháp → rỗng. Người gọi tự kiểm quyền xem lượt khám. */
    public Optional<PrescriptionView> forAppointment(Long appointmentId) {
        return prescriptions.findByAppointmentId(appointmentId)
                .filter(rx -> rx.getStatus() != Prescription.Status.DRAFT)
                .map(rx -> new PrescriptionView(rx.getNationalRxCode(), rx.getStatus().name(),
                        rx.getSignedAt() == null ? null : rx.getSignedAt().atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime(),
                        rx.getDispensedAt() == null ? null : rx.getDispensedAt().atZoneSameInstant(CLINIC_ZONE).toOffsetDateTime(),
                        prescriptions.findItems(rx.getId()).stream().map(PrescriptionService::line).toList()));
    }

    /**
     * Dòng thuốc đã ký / đã phát theo lượt khám (khoá: appointmentId), cho tổng hợp bệnh án. Người gọi tự kiểm quyền và
     * chỉ truyền lượt khám được phép xem.
     */
    public Map<Long, List<PrescriptionLine>> issuedItemsByAppointment(Collection<Long> appointmentIds) {
        Map<Long, List<PrescriptionLine>> out = new LinkedHashMap<>();
        if (appointmentIds.isEmpty()) {
            return out;
        }
        for (PrescriptionItem i : prescriptions.findIssuedItemsForAppointments(appointmentIds)) {
            out.computeIfAbsent(i.getPrescription().getAppointmentId(), k -> new java.util.ArrayList<>()).add(line(i));
        }
        return out;
    }

    /** Thuốc của các đơn đã cấp phát còn trong liệu trình, dùng cho context AI có đồng ý của bệnh nhân. */
    public List<String> currentMedicationContext(Long patientId, LocalDate today) {
        return prescriptions.findCurrentMedicationContext(patientId, today);
    }

    static PrescriptionLine line(PrescriptionItem i) {
        boolean substituted = i.getSubstituteStatus() == PrescriptionItem.SubstituteStatus.APPROVED
                && i.getSubstituteDrug() != null;
        Drug d = substituted ? i.getSubstituteDrug() : i.getDrug();
        return new PrescriptionLine(d.getName(), d.getActiveIngredient(), d.getUnit(), i.getDosage(), i.getDays(),
                i.getQuantity(), substituted, i.intake() == null ? null : i.intake().text());
    }
}
