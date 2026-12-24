package vn.medischedule.pharmacy.service;

/** Đơn nháp cần AI soát. Module ai nghe sau commit; fingerprint xác định đúng nội dung đơn được yêu cầu. */
public record PrescriptionReviewRequested(Long prescriptionId, String fingerprint) {}
