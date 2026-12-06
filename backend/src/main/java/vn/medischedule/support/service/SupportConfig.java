package vn.medischedule.support.service;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Bật @Scheduled cho ping SSE của {@link SupportEventHub} (repo chưa bật scheduling ở chỗ khác). */
@Configuration
@EnableScheduling
public class SupportConfig {
}
