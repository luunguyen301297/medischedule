package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.pharmacy.domain.PrescriptionItem;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PrescriptionItemRepository extends JpaRepository<PrescriptionItem, Long> {
    List<PrescriptionItem> findByPrescriptionId(Long prescriptionId);

    void deleteByPrescriptionId(Long prescriptionId);

    @Query(value = """
            SELECT pi.id AS "itemId", rx.id AS "prescriptionId", rx.appointment_id AS "appointmentId",
                   rx.national_rx_code AS "nationalRxCode", rx.status AS "prescriptionStatus",
                   p.id AS "patientId", p.patient_code AS "patientCode", p.full_name AS "patientName",
                   p.allergy_note AS "allergyNote", st.user_id AS "doctorUserId", st.full_name AS "doctorName",
                   d.id AS "drugId", d.name AS "drugName", d.active_ingredient AS "activeIngredient",
                   d.unit AS "unit", pi.quantity AS "quantity", pi.dosage AS "dosage", pi.days AS "days",
                   sd.id AS "substituteDrugId", sd.name AS "substituteDrugName",
                   sd.active_ingredient AS "substituteActiveIngredient", sd.unit AS "substituteUnit",
                   pi.substitute_status AS "substituteStatus", pi.substitute_note AS "substituteNote",
                   pi.substitute_decided_at AS "substituteDecidedAt"
            FROM prescription_item pi
            JOIN prescription rx ON rx.id = pi.prescription_id
            JOIN appointment a ON a.id = rx.appointment_id
            JOIN patient p ON p.id = a.patient_id
            JOIN staff st ON st.id = a.doctor_id
            JOIN drug d ON d.id = pi.drug_id
            LEFT JOIN drug sd ON sd.id = pi.substitute_drug_id
            WHERE pi.substitute_status IS NOT NULL
              AND (:doctorUserId = 0 OR st.user_id = :doctorUserId)
              AND (:status = '' OR pi.substitute_status = :status)
            ORDER BY CASE pi.substitute_status WHEN 'PENDING' THEN 0 ELSE 1 END, pi.id DESC
            """, nativeQuery = true)
    List<SubstitutionView> findSubstitutions(@Param("doctorUserId") long doctorUserId,
                                             @Param("status") String status);

    interface SubstitutionView {
        Long getItemId();
        Long getPrescriptionId();
        Long getAppointmentId();
        String getNationalRxCode();
        String getPrescriptionStatus();
        Long getPatientId();
        String getPatientCode();
        String getPatientName();
        String getAllergyNote();
        Long getDoctorUserId();
        String getDoctorName();
        Long getDrugId();
        String getDrugName();
        String getActiveIngredient();
        String getUnit();
        Integer getQuantity();
        String getDosage();
        Short getDays();
        Long getSubstituteDrugId();
        String getSubstituteDrugName();
        String getSubstituteActiveIngredient();
        String getSubstituteUnit();
        String getSubstituteStatus();
        String getSubstituteNote();
        Instant getSubstituteDecidedAt();
    }

    @Query(value = """
            SELECT pi.id AS "itemId", rx.status AS "prescriptionStatus",
                   rx.dispensed_at AS "dispensedAt", pi.days AS "days", pi.dosage AS "dosage",
                   COALESCE(sd.name, d.name) AS "drugName",
                   COALESCE(sd.active_ingredient, d.active_ingredient) AS "activeIngredient",
                   a.id AS "appointmentId", a.visit_date AS "visitDate", p.owner_user_id AS "ownerUserId",
                   pi.intake_slots AS "intakeSlots", pi.meal_relation AS "mealRelation",
                   pi.meal_offset_minutes AS "mealOffsetMinutes"
            FROM prescription_item pi
            JOIN prescription rx ON rx.id = pi.prescription_id
            JOIN appointment a ON a.id = rx.appointment_id
            JOIN patient p ON p.id = a.patient_id
            JOIN drug d ON d.id = pi.drug_id
            LEFT JOIN drug sd ON sd.id = pi.substitute_drug_id AND pi.substitute_status = 'APPROVED'
            WHERE pi.id = :itemId
            """, nativeQuery = true)
    Optional<MedicationOwnershipView> findMedicationOwnership(@Param("itemId") Long itemId);

    interface MedicationOwnershipView {
        Long getItemId();
        String getPrescriptionStatus();
        /** Native query trả Instant; khai báo OffsetDateTime thì Spring Data ném lỗi khi đọc. */
        Instant getDispensedAt();
        Short getDays();
        String getDosage();
        String getDrugName();
        String getActiveIngredient();
        Long getAppointmentId();
        String getVisitDate();
        Long getOwnerUserId();
        String getIntakeSlots();
        String getMealRelation();
        Short getMealOffsetMinutes();
    }

    @Query(value = """
            SELECT pi.id AS "itemId", a.id AS "appointmentId", to_char(a.visit_date, 'YYYY-MM-DD') AS "visitDate",
                   COALESCE(sd.name, d.name) AS "drugName", COALESCE(sd.active_ingredient, d.active_ingredient) AS "activeIngredient",
                   pi.dosage AS "dosage", pi.days AS "days",
                   pi.intake_slots AS "intakeSlots", pi.meal_relation AS "mealRelation",
                   pi.meal_offset_minutes AS "mealOffsetMinutes",
                   to_char(rx.dispensed_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYY-MM-DD') AS "dispensedDate"
            FROM prescription_item pi
            JOIN prescription rx ON rx.id = pi.prescription_id
            JOIN appointment a ON a.id = rx.appointment_id
            JOIN patient p ON p.id = a.patient_id
            JOIN drug d ON d.id = pi.drug_id
            LEFT JOIN drug sd ON sd.id = pi.substitute_drug_id AND pi.substitute_status = 'APPROVED'
            WHERE rx.status = 'DISPENSED'
              AND p.owner_user_id = :ownerUserId
              AND p.merged_into_id IS NULL
            ORDER BY a.visit_date DESC, pi.id DESC
            """, nativeQuery = true)
    List<PatientMedicationView> findPatientMedicationItems(@Param("ownerUserId") Long ownerUserId);

    interface PatientMedicationView {
        Long getItemId();
        Long getAppointmentId();
        String getVisitDate();
        String getDrugName();
        String getActiveIngredient();
        String getDosage();
        Short getDays();
        String getDispensedDate();
        String getIntakeSlots();
        String getMealRelation();
        Short getMealOffsetMinutes();
    }
}
