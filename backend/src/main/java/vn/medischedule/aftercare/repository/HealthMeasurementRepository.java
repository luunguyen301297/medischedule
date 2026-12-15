package vn.medischedule.aftercare.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.medischedule.aftercare.domain.HealthMeasurement;

import java.util.Collection;
import java.util.List;

public interface HealthMeasurementRepository extends JpaRepository<HealthMeasurement, Long> {

    List<HealthMeasurement> findByCarePlanIdOrderByMeasuredAtAsc(Long carePlanId);

    List<HealthMeasurement> findByCarePlanIdAndMetricOrderByMeasuredAtAsc(Long carePlanId, HealthMeasurement.Metric metric);

    @Query("""
            select m.carePlan.id as carePlanId, count(m) as unhandledCount
            from HealthMeasurement m
            where m.carePlan.id in :planIds
              and m.alertLevel is not null
              and m.alertHandledAt is null
            group by m.carePlan.id
            """)
    List<UnhandledAlertCountView> countUnhandledByPlanIds(@Param("planIds") Collection<Long> planIds);

    interface UnhandledAlertCountView {
        Long getCarePlanId();
        long getUnhandledCount();
    }
}
