package vn.medischedule.clinic.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.clinic.domain.StaffDocument;

import java.util.List;

public interface StaffDocumentRepository extends JpaRepository<StaffDocument, Long> {

    List<StaffDocument> findByStaffIdOrderByUploadedAtDescIdDesc(Long staffId);

    long countByStaffId(Long staffId);
}
