package vn.medischedule.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.billing.domain.MedicalService;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MedicalServiceRepository extends JpaRepository<MedicalService, Long> {

    /** Mục đang áp dụng của một khoa theo loại; phí chỉ định / phí khám tối đa một dòng nhờ
     *  uq_service_designation_fee_specialty / uq_service_consult_specialty. */
    Optional<MedicalService> findFirstByTypeAndSpecialtyIdAndActiveTrue(MedicalService.Type type, Long specialtyId);

    List<MedicalService> findByTypeAndActiveTrue(MedicalService.Type type);

    /** Giá đang áp dụng gắn khoa của các loại cho trước (tab Theo chuyên khoa). */
    List<MedicalService> findByTypeInAndActiveTrueAndSpecialtyIdIsNotNull(Collection<MedicalService.Type> types);

    boolean existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(MedicalService.Type type, Long specialtyId, Long id);

    /** Trùng tên (không phân biệt hoa thường) trong cùng loại + cùng khoa (null = dùng chung) giữa các dịch vụ đang áp dụng. */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM service s
                           WHERE s.active AND lower(s.name) = lower(:name) AND s.type = :type
                             AND s.specialty_id IS NOT DISTINCT FROM CAST(:specialtyId AS BIGINT) AND s.id <> :id)
            """, nativeQuery = true)
    boolean existsActiveName(@Param("name") String name, @Param("type") String type,
                             @Param("specialtyId") Long specialtyId, @Param("id") long id);
}
