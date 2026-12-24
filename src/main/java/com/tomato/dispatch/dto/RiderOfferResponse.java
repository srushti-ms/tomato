package com.tomato.dispatch.dto;

import com.tomato.dispatch.entity.RiderOffer;
import java.time.Instant;
import java.util.UUID;

public record RiderOfferResponse(UUID id, UUID orderId, UUID riderId, String status, Instant createdAt, Instant expiresAt) {
    public static RiderOfferResponse from(RiderOffer offer) {
        return new RiderOfferResponse(offer.id(), offer.orderId(), offer.riderId(), offer.status(), offer.createdAt(), offer.expiresAt());
    }
}
