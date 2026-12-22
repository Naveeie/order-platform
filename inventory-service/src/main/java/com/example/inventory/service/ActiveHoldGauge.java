package com.example.inventory.service;

import com.example.inventory.model.ReservationStatus;
import com.example.inventory.repository.ReservationRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** Live count of stock holds that have not been confirmed or released yet. */
@Component
public class ActiveHoldGauge {

    public ActiveHoldGauge(ReservationRepository reservations, MeterRegistry registry) {
        Gauge.builder("inventory.holds.active", reservations, r -> r.countByStatus(ReservationStatus.HELD))
                .register(registry);
    }
}
