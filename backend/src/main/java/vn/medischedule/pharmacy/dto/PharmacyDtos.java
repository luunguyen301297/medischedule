package vn.medischedule.pharmacy.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** Response của module pharmacy. */
public final class PharmacyDtos {

    private PharmacyDtos() {}

    /**
     * Đơn thuốc đã ký / đã phát của một lượt khám (khu bệnh nhân, chỉ đọc). status: SIGNED hoặc DISPENSED; đơn DRAFT
     * không trả về (coi như chưa kê — AC-33).
     */
    public record PrescriptionView(String nationalRxCode, String status, OffsetDateTime signedAt,
                                   OffsetDateTime dispensedAt, List<PrescriptionLine> items) {}

    /**
     * Một dòng thuốc. Thuốc thay thế đã được duyệt (APPROVED) thì drug* là thuốc thay thế và substituted = true; đang chờ
     * hoặc bị từ chối thì là thuốc gốc (AC-32). unit vừa là đơn vị số lượng vừa là dạng bào chế (bảng drug không có cột
     * dạng bào chế riêng).
     */
    public record PrescriptionLine(String drugName, String activeIngredient, String unit, String dosage, short days,
                                   int quantity, boolean substituted) {}
}
