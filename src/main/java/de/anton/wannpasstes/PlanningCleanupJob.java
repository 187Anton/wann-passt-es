package de.anton.wannpasstes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Removes expired plannings and their participants. Expired plannings are
 * already rejected on access; this keeps the local database small.
 */
@Component
public class PlanningCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(PlanningCleanupJob.class);

    private final PlanningService planningService;

    public PlanningCleanupJob(PlanningService planningService) {
        this.planningService = planningService;
    }

    @Scheduled(initialDelayString = "PT5M", fixedDelayString = "PT1H")
    public void deleteExpired() {
        int deleted = planningService.deleteExpired(Instant.now());
        if (deleted > 0) {
            log.info("Deleted {} expired plannings", deleted);
        }
    }
}
