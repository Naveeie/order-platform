package com.example.inventory.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Returns stock from holds that expired without being confirmed. Runs inside inventory-service only. */
@Component
public class ReservationHoldReleaser {

    private static final Logger log = LoggerFactory.getLogger(ReservationHoldReleaser.class);

    private final InventoryService inventory;

    public ReservationHoldReleaser(InventoryService inventory) {
        this.inventory = inventory;
    }

    @Scheduled(fixedDelayString = "${app.holds.release-interval}")
    public void releaseExpiredHolds() {
        int released = inventory.releaseExpiredHolds();
        if (released > 0) {
            log.info("Released {} expired stock holds", released);
        }
    }
}
