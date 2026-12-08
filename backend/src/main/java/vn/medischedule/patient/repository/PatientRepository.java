package vn.medischedule.patient.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.patient.domain.Patient;

import java.util.List;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    /** Hồ sơ còn hiệu lực (chưa bị gộp) của một tài khoản. */
    List<Patient> findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(Long ownerUserId);

    /** Hồ sơ còn hiệu lực có đúng SĐT này (tìm khi lễ tân đặt hộ). */
    List<Patient> findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(String phone);

    /** Tìm bệnh nhân cho bác sĩ tra cứu EMR theo Mã BN, CCCD hoặc SĐT (D5). */
    @Query(value = """
            SELECT * FROM patient p
            WHERE p.merged_into_id IS NULL
              AND (UPPER(p.patient_code) LIKE :prefix ESCAPE '\\'
                   OR p.national_id = :exact
                   OR p.phone LIKE :prefix ESCAPE '\\'
                   OR LOWER(p.full_name) LIKE :like ESCAPE '\\')
            ORDER BY p.id DESC
            LIMIT 20
            """, nativeQuery = true)
    List<Patient> searchForDoctor(@Param("exact") String exact, @Param("prefix") String prefix, @Param("like") String like);

    boolean existsByNationalId(String nationalId);

    boolean existsByNationalIdAndIdNot(String nationalId, Long id);
}
