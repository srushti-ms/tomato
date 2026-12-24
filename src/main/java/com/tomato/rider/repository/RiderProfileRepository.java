package com.tomato.rider.repository;



import com.tomato.rider.repository.*;
import com.tomato.rider.entity.*;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface RiderProfileRepository extends JpaRepository<RiderProfile, UUID> {
    Optional<RiderProfile> findByUser_Id(UUID userId);
    @Query("select r.id from RiderProfile r where r.user.id=:id")
    Optional<UUID> findIdByUserId(@Param("id") UUID id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RiderProfile r where r.id=:id")
    Optional<RiderProfile> lockById(@Param("id") UUID id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RiderProfile r where r.user.id=:id")
    Optional<RiderProfile> lockByUserId(@Param("id") UUID id);
    @Query(value="""
        select * from rider_profiles where available
        and (last_location_at is null or last_location_at < :cutoff)
        and (online_since is null or online_since < :cutoff)
        order by id limit 100 for update skip locked
        """, nativeQuery=true)
    List<RiderProfile> lockStale(@Param("cutoff") Instant cutoff);
}
