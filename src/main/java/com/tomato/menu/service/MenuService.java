package com.tomato.menu.service;





import com.tomato.menu.service.*;
import com.tomato.menu.repository.*;
import com.tomato.menu.entity.*;
import com.tomato.menu.dto.*;
import com.tomato.common.exception.ApiException;
import com.tomato.menu.dto.MenuDtos.*;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.restaurant.service.RestaurantService;
import com.tomato.rider.entity.*;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MenuService {
    private final RestaurantService restaurants;
    private final MenuItemRepository items;

    public MenuService(RestaurantService restaurants, MenuItemRepository items) {
        this.restaurants = restaurants; this.items = items;
    }
    private RestaurantProfile owned(UUID userId) {
        return restaurants.requireOwned(userId);
    }
    @Transactional
    public ItemResponse create(UUID userId, ItemRequest request) {
        return ItemResponse.from(items.save(new MenuItem(owned(userId), request)));
    }
    @Transactional
    public ItemResponse update(UUID userId, UUID id, ItemRequest request) {
        var restaurant = owned(userId);
        var item = items.findByIdAndRestaurant_Id(id, restaurant.getId())
                .orElseThrow(() -> ApiException.notFound("Menu item not found"));
        item.update(request);
        return ItemResponse.from(item);
    }
    @Transactional
    public void deactivate(UUID userId, UUID id) {
        var restaurant = owned(userId);
        items.findByIdAndRestaurant_Id(id, restaurant.getId())
                .orElseThrow(() -> ApiException.notFound("Menu item not found")).deactivate();
    }
    @Transactional(readOnly = true)
    public List<ItemResponse> ownMenu(UUID userId) {
        var restaurant = restaurants.findOwned(userId).orElseThrow(() -> ApiException.notFound("Restaurant not found"));
        return items.findByRestaurant_IdOrderByNameAsc(restaurant.getId()).stream().map(ItemResponse::from).toList();
    }
    @Transactional(readOnly = true)
    public List<ItemResponse> publicMenu(UUID restaurantId) {
        var restaurant = restaurants.findActive(restaurantId)
                .orElseThrow(() -> ApiException.notFound("Restaurant not found"));
        return items.findByRestaurant_IdAndAvailableTrueOrderByNameAsc(restaurant.getId()).stream().map(ItemResponse::from).toList();
    }
    @Transactional(readOnly = true)
    public java.util.Map<UUID, MenuItem> availableForOrder(UUID restaurantId, java.util.Collection<UUID> ids) {
        var found = new java.util.HashMap<UUID, MenuItem>();
        for (MenuItem item : items.findAllById(ids)) {
            if (!item.isAvailable() || !item.getRestaurant().getId().equals(restaurantId))
                throw ApiException.badRequest("A requested menu item is unavailable for this restaurant");
            found.put(item.getId(), item);
        }
        return found;
    }
    @Transactional
    public void setActive(UUID id, boolean active) {
        restaurants.setActive(id, active);
    }
}
