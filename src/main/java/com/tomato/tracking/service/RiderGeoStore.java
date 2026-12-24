package com.tomato.tracking.service;



import com.tomato.tracking.service.*;
import com.tomato.tracking.dto.*;
import com.tomato.common.exception.ApiException;
import com.tomato.tracking.dto.LocationResponse;
import java.time.Instant;
import java.util.*;
import org.springframework.data.geo.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class RiderGeoStore {
    static final String GEO="tomato:{riders}:geo", LOCATIONS="tomato:{riders}:locations";
    private static final DefaultRedisScript<Long> WRITE=new DefaultRedisScript<>("""
        redis.call('GEOADD',KEYS[1],ARGV[1],ARGV[2],ARGV[3])
        redis.call('HSET',KEYS[2],ARGV[3],ARGV[5]..','..ARGV[1]..','..ARGV[4])
        return 1
        """, Long.class);
    private final StringRedisTemplate redis;
    public RiderGeoStore(StringRedisTemplate redis) { this.redis=redis; }

    public static void validate(double latitude, double longitude) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude) ||
            latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180)
            throw ApiException.badRequest("Invalid coordinates");
    }
    private static double geoLatitude(double latitude) {
        return Math.max(-85.05112878,Math.min(85.05112878,latitude));
    }
    public LocationResponse put(UUID id, double latitude, double longitude, Instant now) {
        validate(latitude,longitude);
        long millis=now.toEpochMilli();
        redis.execute(WRITE,List.of(GEO,LOCATIONS),Double.toString(longitude),Double.toString(geoLatitude(latitude)),
                id.toString(),Long.toString(millis),Double.toString(latitude));
        return new LocationResponse(id,latitude,longitude,Instant.ofEpochMilli(millis));
    }
    public Optional<LocationResponse> get(UUID id) {
        Object value=redis.opsForHash().get(LOCATIONS,id.toString());
        if (!(value instanceof String text)) return Optional.empty();
        String[] parts=text.split(",");
        return Optional.of(new LocationResponse(id,Double.parseDouble(parts[0]),Double.parseDouble(parts[1]),
                Instant.ofEpochMilli(Long.parseLong(parts[2]))));
    }
    public Map<UUID,LocationResponse> locations(List<UUID> ids) {
        if(ids.isEmpty()) return Map.of();
        var values=redis.<String,String>opsForHash().multiGet(LOCATIONS,ids.stream().map(UUID::toString).toList());
        var result=new HashMap<UUID,LocationResponse>();
        for(int i=0;i<ids.size();i++) {
            if(values.get(i)==null) continue;
            String[] parts=values.get(i).split(",");
            UUID id=ids.get(i);
            result.put(id,new LocationResponse(id,Double.parseDouble(parts[0]),Double.parseDouble(parts[1]),Instant.ofEpochMilli(Long.parseLong(parts[2]))));
        }
        return result;
    }
    public void removeFromGeo(UUID id) { redis.opsForZSet().remove(GEO,id.toString()); }
    public List<UUID> nearby(double latitude, double longitude, double radiusKm) {
        validate(latitude,longitude);
        if (!Double.isFinite(radiusKm) || radiusKm <= 0 || radiusKm > 1000)
            throw ApiException.badRequest("Radius must be between 0 and 1000 km");
        // Redis GEO uses Web Mercator latitude limits. Store the exact coordinates in
        // the accompanying hash and expand candidate searches near the poles.
        boolean polar=Math.abs(latitude)+radiusKm/110.0 >= 85.0;
        double candidateRadius=radiusKm+(polar ? 1110.0 : 0.01);
        var results=redis.opsForGeo().radius(GEO,new Circle(new Point(longitude,geoLatitude(latitude)),
                new Distance(candidateRadius,Metrics.KILOMETERS)));
        if (results == null || results.getContent().isEmpty()) return List.of();
        var ids=results.getContent().stream().map(r -> r.getContent().getName()).toList();
        var locations=redis.<String,String>opsForHash().multiGet(LOCATIONS,ids);
        var found=new ArrayList<UUID>();
        for (int i=0;i<ids.size();i++) {
            String value=locations.get(i);
            if (value == null) continue;
            String[] parts=value.split(",");
            if (distanceKm(latitude,longitude,Double.parseDouble(parts[0]),Double.parseDouble(parts[1])) <= radiusKm)
                found.add(UUID.fromString(ids.get(i)));
        }
        return found;
    }
    public static double distanceKm(double lat1,double lon1,double lat2,double lon2) {
        double a=Math.pow(Math.sin(Math.toRadians(lat2-lat1)/2),2)
            +Math.cos(Math.toRadians(lat1))*Math.cos(Math.toRadians(lat2))
            *Math.pow(Math.sin(Math.toRadians(lon2-lon1)/2),2);
        return 6371.0088*2*Math.asin(Math.sqrt(Math.min(1,a)));
    }
}
