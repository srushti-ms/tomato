package com.tomato.dispatch.service;

import com.tomato.tracking.service.TrackingEventRecorder;





import com.tomato.dispatch.service.*;
import com.tomato.dispatch.repository.*;
import com.tomato.dispatch.entity.*;
import com.tomato.dispatch.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.dispatch.repository.DispatchStore.*;
import com.tomato.order.dto.*;
import com.tomato.order.entity.*;
import com.tomato.order.repository.*;
import com.tomato.order.service.*;
import com.tomato.order.entity.OrderPaymentStatus;
import com.tomato.rider.controller.*;
import com.tomato.rider.dto.*;
import com.tomato.rider.entity.*;
import com.tomato.rider.repository.*;
import com.tomato.rider.service.*;
import com.tomato.dispatch.entity.RiderOffer;
import com.tomato.dispatch.dto.RiderOfferResponse;
import com.tomato.tracking.service.*;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispatchService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(DispatchService.class);
    private final DispatchStore store;
    private final FoodOrderRepository orders;
    private final RiderProfileRepository riders;
    private final ActiveRiderOrderCounter counts;
    private final RiderService riderService;
    private final RiderGeoStore geo;
    private final double radiusKm;
    private final TrackingEventRecorder tracking;
    public DispatchService(DispatchStore store,FoodOrderRepository orders,RiderProfileRepository riders,
            ActiveRiderOrderCounter counts,RiderService riderService,RiderGeoStore geo, TrackingEventRecorder tracking,
            @org.springframework.beans.factory.annotation.Value("${tomato.dispatch.radius-km:25}") double radiusKm) {
        this.store=store; this.orders=orders; this.riders=riders; this.counts=counts;
        this.riderService=riderService; this.geo=geo;
        this.tracking=tracking;
        if(!Double.isFinite(radiusKm) || radiusKm<=0 || radiusKm>1000) throw new IllegalArgumentException("Invalid dispatch radius");
        this.radiusKm=radiusKm;
    }
    // Runs in the order transition transaction.
    public void enqueue(UUID id) { store.enqueue(id); }
    public void cancel(UUID id) {
        store.lockJob(id).ifPresent(job -> {
            Instant now=store.now();
            store.cancelPending(id,now);
            store.state(id,"CANCELLED",now,job.retries());
        });
    }
    private FoodOrder lockOrder(UUID id) {
        return orders.lockById(id).orElseThrow(() -> ApiException.notFound("Order not found"));
    }
    private boolean eligible(FoodOrder o) {
        return o.getStatus()==OrderStatus.READY && o.getPaymentStatus()==OrderPaymentStatus.PAID && o.getAssignedRider()==null;
    }
    @Transactional
    public void process(UUID id) {
        var order=orders.lockById(id).orElse(null);
        if(order==null) return;
        var job=store.lockJob(id).orElse(null);
        if(job==null || !job.state().equals("QUEUED")) return;
        Instant now=store.now();
        if(!eligible(order)) {
            store.state(id,order.getAssignedRider()!=null ? "ASSIGNED" : "CANCELLED",now,job.retries());
            return;
        }
        Double lat=order.getRestaurant().getPickupLatitude(), lon=order.getRestaurant().getPickupLongitude();
        if(lat==null || lon==null || !Double.isFinite(lat) || !Double.isFinite(lon)
                || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            log.warn("Dispatch waiting for valid restaurant coordinates. orderId={}, restaurantId={}",
                    id, order.getRestaurant().getId());
            retry(job,now);
            return;
        }
        Set<UUID> attempted=store.attempted(id);
        var candidates=riderService.nearby(lat,lon,radiusKm).stream().filter(r -> !attempted.contains(r)).toList();
        var locations=geo.locations(candidates);
        UUID best=null; double bestDistance=Double.POSITIVE_INFINITY;
        int missingLocation=0, unavailable=0, atCapacity=0;
        for(var rider:riders.findAllById(candidates)) {
            var location=locations.get(rider.getId());
            if(location==null) { missingLocation++; continue; }
            if(!rider.isAvailable()) { unavailable++; continue; }
            if(counts.activeCount(rider.getId())>=rider.getCapacity()) { atCapacity++; continue; }
            double distance=RiderGeoStore.distanceKm(lat,lon,location.latitude(),location.longitude());
            if(distance<bestDistance || (distance==bestDistance && (best==null || rider.getId().compareTo(best)<0))) {
                best=rider.getId(); bestDistance=distance;
            }
        }
        if(best==null) {
            log.info("Dispatch waiting for eligible rider. orderId={}, restaurantId={}, radiusKm={}, nearbyNotAttempted={}, attempted={}, missingLocation={}, unavailable={}, atCapacity={}",
                    id, order.getRestaurant().getId(), radiusKm, candidates.size(), attempted.size(),
                    missingLocation, unavailable, atCapacity);
            retry(job,now);
            return;
        }
        RiderOffer offer;
        try {
            offer=store.createOffer(id,best,store.now());
        } catch (RuntimeException e) {
            log.error("Dispatch offer creation failed. orderId={}, restaurantId={}, riderId={}",
                    id, order.getRestaurant().getId(), best, e);
            throw e;
        }
        store.state(id,"OFFERED",offer.expiresAt(),0);
    }
    private void retry(Job job,Instant now) {
        int retry=Math.min(job.retries()+1,16);
        long delay=Math.min(300,5L << Math.min(retry-1,6));
        store.state(job.orderId(),"WAITING",now.plusSeconds(delay),retry);
    }
    @Transactional
    public void expire(UUID id) {
        lockOrder(id);
        var job=store.lockJob(id).orElse(null);
        if(job==null || !job.state().equals("OFFERED")) return;
        Instant now=store.now();
        if(now.isBefore(job.due())) return;
        store.findPending(id).ifPresent(o -> store.respond(o.id(),"EXPIRED",now));
        store.state(id,"WAITING",now,0);
    }
    @Transactional(readOnly=true)
    public List<RiderOfferResponse> offers(TomatoPrincipal p,UUID riderId) {
        requireOwner(p,riderId);
        return store.offers(riderId).stream().map(RiderOfferResponse::from).toList();
    }
    private void requireOwner(TomatoPrincipal p,UUID id) {
        if(p.role()!=Role.RIDER) throw ApiException.forbidden("Rider role required");
        var riderId=riders.findIdByUserId(p.userId()).orElseThrow(() -> ApiException.notFound("Rider not found"));
        if(!riderId.equals(id)) throw ApiException.notFound("Rider not found");
    }
    @Transactional
    public RiderOfferResponse respond(TomatoPrincipal p,UUID riderId,UUID offerId,boolean accept) {
        requireOwner(p,riderId);
        var initial=store.findOffer(offerId).filter(o -> o.riderId().equals(riderId))
            .orElseThrow(() -> ApiException.notFound("Offer not found"));
        var order=lockOrder(initial.orderId());
        var job=store.lockJob(initial.orderId()).orElseThrow(() -> ApiException.conflict("Dispatch unavailable"));
        var rider=riders.lockById(riderId).orElseThrow(() -> ApiException.notFound("Rider not found"));
        var offer=store.findOffer(offerId).orElseThrow(() -> ApiException.notFound("Offer not found"));
        Instant now=store.now();
        if(!offer.status().equals("PENDING") || !job.state().equals("OFFERED") || !now.isBefore(offer.expiresAt()))
            throw ApiException.conflict("Offer is no longer active");
        if(!eligible(order)) throw ApiException.conflict("Order is no longer eligible");
        if(accept) {
            if(!rider.isAvailable() || rider.getLastLocationAt()==null ||
               rider.getLastLocationAt().isBefore(now.minusSeconds(60)) || counts.activeCount(riderId)>=rider.getCapacity())
                throw ApiException.conflict("Rider is offline or at capacity");
            order.assignRider(rider);
            tracking.assigned(order.getId(), riderId);
            store.respond(offerId,"ACCEPTED",now);
            store.state(order.getId(),"ASSIGNED",now,0);
        } else {
            store.respond(offerId,"REJECTED",now);
            store.state(order.getId(),"WAITING",now,0);
        }
        return RiderOfferResponse.from(store.findOffer(offerId).orElseThrow());
    }
}
