package vn.medischedule.pharmacy.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.medischedule.pharmacy.domain.Drug;

public interface DrugRepository extends JpaRepository<Drug, Long> {
}
