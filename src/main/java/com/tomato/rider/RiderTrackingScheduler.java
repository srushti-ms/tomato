package com.tomato.rider;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RiderTrackingScheduler {
    private final RiderService riders;
    public RiderTrackingScheduler(RiderService riders) { this.riders=riders; }
    @Scheduled(fixedDelayString="${tomato.rider.stale-check-ms:10000}", initialDelayString="${tomato.rider.stale-check-ms:10000}")
    public void checkStale() { riders.markStaleOffline(); }
}
