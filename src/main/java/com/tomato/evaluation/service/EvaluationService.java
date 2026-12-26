package com.tomato.evaluation.service;

import com.tomato.auth.dto.RegisterRequest;
import com.tomato.auth.security.JwtService;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.auth.service.AuthService;
import com.tomato.common.exception.ApiException;
import com.tomato.evaluation.dto.EvaluationDtos;
import com.tomato.evaluation.dto.EvaluationDtos.Actor;
import com.tomato.evaluation.dto.EvaluationDtos.ActorRequest;
import com.tomato.evaluation.dto.EvaluationDtos.ActorResponse;
import com.tomato.evaluation.dto.EvaluationDtos.RiderActor;
import com.tomato.rider.entity.RiderProfile;
import com.tomato.rider.repository.RiderProfileRepository;
import com.tomato.rider.service.RiderService;
import com.tomato.tracking.dto.LocationRequest;
import com.tomato.tracking.service.RiderGeoStore;
import com.tomato.user.entity.Role;
import com.tomato.user.entity.User;
import com.tomato.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates fully usable evaluator accounts (users, profiles, credentials and locations) so
 * load generation and evaluation tooling can act as real riders, restaurants and
 * customers. The feature is disabled unless app.evaluator.enabled is true.
 */
@Service
public class EvaluationService {
    private static final Logger log = LoggerFactory.getLogger(EvaluationService.class);

    private final AuthService auth;
    private final UserRepository users;
    private final RiderProfileRepository riderProfiles;
    private final RiderService riders;
    private final RiderGeoStore geo;
    private final JwtService jwt;
    private final boolean enabled;

    public EvaluationService(AuthService auth, UserRepository users, RiderProfileRepository riderProfiles,
            RiderService riders, RiderGeoStore geo, JwtService jwt,
            @Value("${app.evaluator.enabled:false}") boolean enabled) {
        this.auth = auth;
        this.users = users;
        this.riderProfiles = riderProfiles;
        this.riders = riders;
        this.geo = geo;
        this.jwt = jwt;
        this.enabled = enabled;
    }

    @Transactional
    public ActorResponse actors(ActorRequest request) {
        if (!enabled) throw ApiException.notFound("Resource not found");
        if (request.riders() == 0 && request.restaurants() == 0 && request.customers() == 0)
            throw ApiException.badRequest("At least one actor count is required");
        RiderGeoStore.validate(request.near().lat(), request.near().lng());
        var riderActors = new ArrayList<RiderActor>();
        var restaurantActors = new ArrayList<Actor>();
        var customerActors = new ArrayList<Actor>();
        var geoMembers = new ArrayList<UUID>();
        try {
            for (int i = 0; i < request.riders(); i++)
                riderActors.add(rider(request.riderCapacity(), request.near().lat(), request.near().lng(), geoMembers));
            for (int i = 0; i < request.restaurants(); i++)
                restaurantActors.add(actor(Role.RESTAURANT, request.near().lat(), request.near().lng()));
            for (int i = 0; i < request.customers(); i++)
                customerActors.add(actor(Role.CUSTOMER, null, null));
        } catch (DataAccessException failure) {
            // The PostgreSQL transaction rolls the persisted users back; Redis GEO members
            // written earlier in this request must not survive a failed initialization.
            for (UUID riderProfileId : geoMembers) {
                try { geo.removeFromGeo(riderProfileId); }
                catch (DataAccessException unremoved) { /* eligibility filters it out */ }
            }
            log.warn("Evaluation actor initialization failed exception={}", failure.getClass().getName());
            throw ApiException.serviceUnavailable("Evaluation actors could not be initialized");
        }
        return new ActorResponse(riderActors, restaurantActors, customerActors);
    }

    private RiderActor rider(int capacity, double latitude, double longitude, ArrayList<UUID> geoMembers) {
        var user = create(Role.RIDER, null, null);
        var profile = riderProfiles.findByUser_Id(user.getId())
                .orElseThrow(() -> ApiException.serviceUnavailable("Evaluation actors could not be initialized"));
        profile.setCapacity(capacity);
        user.updateLocation(latitude, longitude);
        var principal = principal(user);
        riders.availability(principal, true);
        var profileId = profile.getId();
        geoMembers.add(profileId);
        riders.updateLocation(principal, profileId, new LocationRequest(latitude, longitude));
        return new RiderActor(user.getId(), jwt.generate(user), capacity);
    }

    private Actor actor(Role role, Double latitude, Double longitude) {
        var user = create(role, latitude, longitude);
        return new Actor(user.getId(), jwt.generate(user));
    }

    /** Reuses the public registration path so passwords, uniqueness and profiles stay consistent. */
    private User create(Role role, Double latitude, Double longitude) {
        String unique = UUID.randomUUID().toString();
        var registered = auth.register(new RegisterRequest("eval-" + unique + "@eval.invalid",
                "Evaluator!" + unique, role.name(), null, latitude, longitude,
                role == Role.RESTAURANT ? "Evaluator Kitchen" : null, null));
        return users.findById(registered.id())
                .orElseThrow(() -> ApiException.serviceUnavailable("Evaluation actors could not be initialized"));
    }

    private static TomatoPrincipal principal(User user) {
        return new TomatoPrincipal(user.getId(), user.getEmail(), user.getRole());
    }
}
