package vn.medischedule.patient.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.patient.domain.Patient;

import java.util.List;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    String RECEPTION_SEARCH_FILTER = """
            FROM patient
            WHERE merged_into_id IS NULL
              AND (:q = ''
                   OR full_name ILIKE :qLike ESCAPE '\\'
                   OR phone ILIKE :qLike ESCAPE '\\'
                   OR COALESCE(national_id, '') ILIKE :qLike ESCAPE '\\'
                   OR patient_code ILIKE :qLike ESCAPE '\\')
            """;

    /** Hồ sơ còn hiệu lực (chưa bị gộp) của một tài khoản. */
    List<Patient> findByOwnerUserIdAndMergedIntoIsNullOrderByIdAsc(Long ownerUserId);

    /** Hồ sơ còn hiệu lực có đúng SĐT này (tìm khi lễ tân đặt hộ). */
    List<Patient> findTop20ByPhoneAndMergedIntoIsNullOrderByIdAsc(String phone);

    @Query(value = "SELECT * " + RECEPTION_SEARCH_FILTER + " ORDER BY id DESC LIMIT :limit OFFSET :offset",
            nativeQuery = true)
    List<Patient> searchForReception(@Param("q") String q, @Param("qLike") String qLike,
                                     @Param("limit") int limit, @Param("offset") long offset);

    @Query(value = "SELECT count(*) " + RECEPTION_SEARCH_FILTER, nativeQuery = true)
    long countForReception(@Param("q") String q, @Param("qLike") String qLike);

    boolean existsByNationalId(String nationalId);

    boolean existsByNationalIdAndIdNot(String nationalId, Long id);
}
