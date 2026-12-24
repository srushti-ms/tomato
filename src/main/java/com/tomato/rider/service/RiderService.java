package com.tomato.rider.service;




import com.tomato.rider.service.*;
import com.tomato.rider.repository.*;
import com.tomato.rider.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.rider.dto.RiderDtos.*;
import com.tomato.tracking.dto.LocationRequest;
import com.tomato.tracking.dto.LocationResponse;
import com.tomato.tracking.service.RiderGeoStore;
import com.tomato.tracking.service.TrackingEventRecorder;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.time.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RiderService {
    private static final Logger log=LoggerFactory.getLogger(RiderService.class);
    static final Duration TIMEOUT=Duration.ofSeconds(60);
    private final RiderProfileRepository riders;
    private final ActiveRiderOrderCounter orders;
    private final RiderGeoStore geo;
    private final Clock clock;
    private final TrackingEventRecorder tracking;

    public RiderService(RiderProfileRepository riders, ActiveRiderOrderCounter orders, RiderGeoStore geo, Clock clock, TrackingEventRecorder tracking) {
        this.riders=riders; this.orders=orders; this.geo=geo; this.clock=clock;
        this.tracking=tracking;
    }
    private void requireRider(TomatoPrincipal p) {
        if (p.role()!=Role.RIDER) throw ApiException.forbidden("Rider role required");
    }
    private RiderProfile own(TomatoPrincipal p) {
        requireRider(p);
        return riders.lockByUserId(p.userId()).orElseThrow(() -> ApiException.notFound("Rider not found"));
    }
    private RiderResponse response(RiderProfile r) {
        return new RiderResponse(r.getId(),r.isAvailable(),r.getCapacity(),orders.activeCount(r.getId()),r.getLastLocationAt());
    }
    @Transactional(readOnly=true)
    public RiderResponse me(TomatoPrincipal p) {
        requireRider(p);
        return response(riders.findByUser_Id(p.userId()).orElseThrow(() -> ApiException.notFound("Rider not found")));
    }
    @Transactional
    public RiderResponse availability(TomatoPrincipal p, boolean available) {
        var r=own(p);
        if (r.isAvailable() != available) {
            if (!available && orders.activeCount(r.getId()) > 0)
                throw ApiException.conflict("Rider has active orders");
            r.setAvailability(available,clock.instant());
            if (!available) removeGeo(r.getId());
        }
        return response(r);
    }
    @Transactional
    public LocationResponse updateLocation(TomatoPrincipal p, UUID id, LocationRequest request) {
        requireRider(p);
        RiderGeoStore.validate(request.latitude(),request.longitude());
        var r=own(p);
        if (!r.getId().equals(id)) throw ApiException.notFound("Rider not found");
        if (!r.isAvailable()) throw ApiException.conflict("Go online before updating location");
        var now=Instant.ofEpochMilli(clock.millis());
        var result=geo.put(id,request.latitude(),request.longitude(),now);
        r.recordLocation(now);
        for (UUID orderId : orders.activeOrderIds(id))
            tracking.location(orderId, id, request.latitude(), request.longitude(), now);
        return result;
    }
    @Transactional(readOnly=true)
    public LocationResponse location(TomatoPrincipal p, UUID id) {
        if (p.role()!=Role.ADMIN) {
            requireRider(p);
            var r=riders.findByUser_Id(p.userId()).orElseThrow(() -> ApiException.notFound("Rider not found"));
            if (!r.getId().equals(id)) throw ApiException.notFound("Rider not found");
        } else if (!riders.existsById(id)) throw ApiException.notFound("Rider not found");
        return geo.get(id).orElseThrow(() -> ApiException.notFound("Location not found"));
    }
    @Transactional
    public int markStaleOffline() {
        var now=clock.instant();
        var stale=riders.lockStale(now.minus(TIMEOUT));
        for (var r:stale) {
            r.setAvailability(false,now);
            removeGeo(r.getId());
        }
        return stale.size();
    }
    private void removeGeo(UUID id) {
        try { geo.removeFromGeo(id); }
        catch (DataAccessException e) { log.warn("Could not remove offline rider from GEO; lookup filters availability"); }
    }
    // Internal lookup for future dispatch. PostgreSQL filters stale or offline GEO members.
    @Transactional(readOnly=true)
    public List<UUID> nearby(double latitude, double longitude, double radiusKm) {
        var ids=geo.nearby(latitude,longitude,radiusKm);
        var cutoff=clock.instant().minus(TIMEOUT);
        var eligible=new HashSet<UUID>();
        for (var r:riders.findAllById(ids))
            if (r.isAvailable() && r.getLastLocationAt()!=null && !r.getLastLocationAt().isBefore(cutoff))
                eligible.add(r.getId());
        return ids.stream().filter(eligible::contains).toList();
    }
}
