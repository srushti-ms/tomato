package com.tomato.order.service;

import com.tomato.tracking.service.TrackingEventRecorder;





import com.tomato.order.service.*;
import com.tomato.order.repository.*;
import com.tomato.order.entity.*;
import com.tomato.order.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.menu.entity.MenuItem;
import com.tomato.menu.service.MenuService;
import com.tomato.restaurant.service.RestaurantService;
import com.tomato.order.dto.OrderDtos.*;
import com.tomato.payment.service.PaymentVerification;
import com.tomato.order.entity.OrderPaymentStatus;
import com.tomato.dispatch.service.DispatchService;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
    private final UserRepository users;
    private final RestaurantService restaurants;
    private final MenuService menu;
    private final FoodOrderRepository orders;
    private final IdempotencyRepository keys;
    private final PaymentVerification payments;
    private final RiderOrderAuthorization riders;
    private final DispatchService dispatch;
    private final TrackingEventRecorder tracking;

    public OrderService(UserRepository users, RestaurantService restaurants, MenuService menu,
            FoodOrderRepository orders, IdempotencyRepository keys, PaymentVerification payments, RiderOrderAuthorization riders, DispatchService dispatch, TrackingEventRecorder tracking) {
        this.users=users; this.restaurants=restaurants; this.menu=menu; this.orders=orders;
        this.keys=keys; this.payments=payments; this.riders=riders; this.dispatch=dispatch;
        this.tracking=tracking;
    }

    @Transactional
    public OrderResponse place(TomatoPrincipal principal, CreateRequest request, String key) {
        if (principal.role() != Role.CUSTOMER) throw ApiException.forbidden("Customer role required");
        if (key != null && !key.matches("[A-Za-z0-9._:-]{1,128}")) throw ApiException.badRequest("Invalid idempotency key");
        var quantities = canonicalLines(request);
        String hash = fingerprint(request.restaurantId(), quantities);
        // Serialize requests for the same customer before checking the unique key.
        User customer = users.lockById(principal.userId()).orElseThrow(() -> ApiException.unauthorized("Unauthorized"));
        if (customer.getRole() != Role.CUSTOMER) throw ApiException.forbidden("Customer role required");
        if (key != null) {
            var existing = keys.findByCustomer_IdAndRequestKey(customer.getId(), key);
            if (existing.isPresent()) {
                if (!existing.get().getPayloadHash().equals(hash)) throw ApiException.conflict("Idempotency key used with a different request");
                return OrderResponse.from(existing.get().getOrder());
            }
        }
        var restaurant = restaurants.requireActive(request.restaurantId());
        Map<UUID, MenuItem> found = menu.availableForOrder(restaurant.getId(), quantities.keySet());
        var order = new FoodOrder(customer, restaurant);
        for (var line : quantities.entrySet()) {
            MenuItem item = found.get(line.getKey());
            if (item == null || !item.isAvailable() || !item.getRestaurant().getId().equals(restaurant.getId()))
                throw ApiException.badRequest("A requested menu item is unavailable for this restaurant");
            order.addItem(item, line.getValue());
        }
        orders.saveAndFlush(order);
        tracking.status(order.getId(), order.getStatus());
        if (key != null) keys.saveAndFlush(new IdempotencyRecord(customer, key, hash, order));
        return OrderResponse.from(order);
    }

    private SortedMap<UUID,Integer> canonicalLines(CreateRequest request) {
        if (request == null || request.restaurantId() == null || request.items() == null
                || request.items().isEmpty() || request.items().size() > 100)
            throw ApiException.badRequest("Invalid order items");
        var result = new TreeMap<UUID,Integer>();
        for (var line : request.items()) {
            if (line == null || line.menuItemId() == null || line.quantity() < 1 || line.quantity() > 100
                    || result.putIfAbsent(line.menuItemId(), line.quantity()) != null)
                throw ApiException.badRequest("Invalid or duplicate order item");
        }
        return result;
    }

    private String fingerprint(UUID restaurant, SortedMap<UUID,Integer> lines) {
        StringBuilder canonical = new StringBuilder(restaurant.toString());
        lines.forEach((id, quantity) -> canonical.append('|').append(id).append(':').append(quantity));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    @Transactional(readOnly=true)
    public OrderResponse get(TomatoPrincipal principal, UUID id) {
        var order=orders.findById(id).orElseThrow(() -> ApiException.notFound("Order not found"));
        requireAccess(principal, order);
        return OrderResponse.from(order);
    }

    @Transactional(readOnly=true)
    public PageResponse<OrderResponse> history(TomatoPrincipal principal, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw ApiException.badRequest("Invalid pagination");
        var pageable=PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<FoodOrder> result = switch (principal.role()) {
            case CUSTOMER -> orders.findByCustomer_Id(principal.userId(), pageable);
            case RESTAURANT -> {
                var restaurant=restaurants.findOwned(principal.userId()).orElseThrow(() -> ApiException.notFound("Restaurant not found"));
                yield orders.findByRestaurant_Id(restaurant.getId(), pageable);
            }
            case ADMIN -> orders.findAll(pageable);
            case RIDER -> throw ApiException.forbidden("Rider order assignment is unavailable");
        };
        return new PageResponse<>(result.getContent().stream().map(OrderResponse::from).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    private void requireAccess(TomatoPrincipal p, FoodOrder order) {
        boolean allowed=switch (p.role()) {
            case CUSTOMER -> order.getCustomer().getId().equals(p.userId());
            case RESTAURANT -> restaurants.findOwned(p.userId())
                    .map(r -> r.getId().equals(order.getRestaurant().getId())).orElse(false);
            case RIDER -> riders.isAssigned(p.userId(), order.getId());
            case ADMIN -> true;
        };
        if (!allowed) throw ApiException.notFound("Order not found");
    }

    @Transactional
    public OrderResponse transition(TomatoPrincipal principal, UUID id, OrderStatus next) {
        var order=orders.lockById(id).orElseThrow(() -> ApiException.notFound("Order not found"));
        requireAccess(principal, order);
        boolean permitted=switch (principal.role()) {
            case CUSTOMER -> next == OrderStatus.CANCELLED && order.getStatus() == OrderStatus.PLACED;
            case RESTAURANT -> next == OrderStatus.ACCEPTED || next == OrderStatus.READY;
            case RIDER -> next == OrderStatus.PICKED_UP || next == OrderStatus.DELIVERED;
            case ADMIN -> true;
        };
        if (!permitted) throw ApiException.forbidden("Status change not permitted");
        if (!order.getStatus().permits(next)) throw ApiException.conflict("Invalid order status transition");
        if (next == OrderStatus.ACCEPTED && !payments.isPaid(id))
            throw ApiException.conflict("Payment has not been verified");
        User actor=users.findById(principal.userId()).orElseThrow(() -> ApiException.unauthorized("Unauthorized"));
        if (actor.getRole() != principal.role()) throw ApiException.unauthorized("Unauthorized");
        order.changeStatus(next, actor, principal.role());
        if (next == OrderStatus.READY && order.getPaymentStatus() == OrderPaymentStatus.PAID) dispatch.enqueue(id);
        if (next == OrderStatus.CANCELLED) dispatch.cancel(id);
        orders.saveAndFlush(order);
        tracking.status(id, next);
        return OrderResponse.from(order);
    }
}
