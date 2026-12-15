package vn.medischedule.auth.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import vn.medischedule.auth.domain.TrustedDevice;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface TrustedDeviceRepository extends JpaRepository<TrustedDevice, Long> {

    Optional<TrustedDevice> findByUserIdAndTokenHashAndExpiresAtAfter(Long userId, String tokenHash, OffsetDateTime now);

    long countByUserIdAndExpiresAtAfter(Long userId, OffsetDateTime now);

    @Modifying
    void deleteByUserId(Long userId);
}
