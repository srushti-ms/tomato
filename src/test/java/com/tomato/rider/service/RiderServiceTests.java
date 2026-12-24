package com.tomato.rider.service;
import com.tomato.order.repository.RiderOrderCountRepository;

import com.tomato.rider.repository.RiderProfileRepository;
import com.tomato.tracking.service.RiderGeoStore;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RiderServiceTests {
    final UUID userId=UUID.randomUUID(), riderId=UUID.randomUUID();
    final RiderProfileRepository riders=mock(RiderProfileRepository.class);
    final RiderOrderCountRepository orders=mock(RiderOrderCountRepository.class);
    final RiderGeoStore geo=mock(RiderGeoStore.class);
    final Instant now=Instant.parse("2026-01-01T00:00:00Z");
    final RiderService service=new RiderService(riders,orders,geo,Clock.fixed(now,ZoneOffset.UTC),
            mock(com.tomato.tracking.service.TrackingEventRecorder.class));
    final TomatoPrincipal rider=new TomatoPrincipal(userId,"r@example.invalid",Role.RIDER);
    RiderProfile profile(boolean available) {
        var p=org.springframework.beans.BeanUtils.instantiateClass(RiderProfile.class);
        ReflectionTestUtils.setField(p,"id",riderId);
        p.setAvailability(available,now);
        when(riders.lockByUserId(userId)).thenReturn(Optional.of(p));
        return p;
    }
    @Test void availabilityAndCapacity() {
        var p=profile(false);
        assertThat(p.getCapacity()).isEqualTo(2);
        assertThat(service.availability(rider,true).available()).isTrue();
        assertThat(service.availability(rider,false).available()).isFalse();
        verify(geo).removeFromGeo(riderId);
    }
    @Test void cannotGoOfflineWithActiveOrders() {
        var p=profile(true);
        when(orders.activeCount(riderId)).thenReturn(1L);
        assertThatThrownBy(() -> service.availability(rider,false)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(p.isAvailable()).isTrue();
        verifyNoInteractions(geo);
    }
    @Test void rejectsNonRiderAndInvalidCoordinates() {
        var customer=new TomatoPrincipal(userId,"c@example.invalid",Role.CUSTOMER);
        assertThatThrownBy(() -> service.availability(customer,true)).isInstanceOf(ApiException.class);
        for (double[] point:new double[][]{{91,0},{0,181},{Double.NaN,0},{0,Double.POSITIVE_INFINITY}})
            assertThatThrownBy(() -> RiderGeoStore.validate(point[0],point[1])).isInstanceOf(ApiException.class);
        assertThatCode(() -> RiderGeoStore.validate(90,180)).doesNotThrowAnyException();
    }
    @Test void staleCheckIsRepeatable() {
        var p=profile(true);
        when(riders.lockStale(now.minusSeconds(60))).thenReturn(List.of(p),List.of());
        assertThat(service.markStaleOffline()).isEqualTo(1);
        assertThat(service.markStaleOffline()).isZero();
        assertThat(p.isAvailable()).isFalse();
        verify(geo,times(1)).removeFromGeo(riderId);
    }
}
