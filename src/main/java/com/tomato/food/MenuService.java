package com.tomato.food;

import com.tomato.common.exception.ApiException;
import com.tomato.food.MenuDtos.*;
import com.tomato.user.*;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MenuService {
    private final RestaurantProfileRepository restaurants;
    private final MenuItemRepository items;

    public MenuService(RestaurantProfileRepository restaurants, MenuItemRepository items) {
        this.restaurants = restaurants; this.items = items;
    }
    private RestaurantProfile owned(UUID userId) {
        return restaurants.lockByUserId(userId).orElseThrow(() -> ApiException.notFound("Restaurant not found"));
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
        var restaurant = restaurants.findByUser_Id(userId).orElseThrow(() -> ApiException.notFound("Restaurant not found"));
        return items.findByRestaurant_IdOrderByNameAsc(restaurant.getId()).stream().map(ItemResponse::from).toList();
    }
    @Transactional(readOnly = true)
    public List<ItemResponse> publicMenu(UUID restaurantId) {
        var restaurant = restaurants.findById(restaurantId).filter(RestaurantProfile::isActive)
                .orElseThrow(() -> ApiException.notFound("Restaurant not found"));
        return items.findByRestaurant_IdAndAvailableTrueOrderByNameAsc(restaurant.getId()).stream().map(ItemResponse::from).toList();
    }
    @Transactional
    public void setActive(UUID id, boolean active) {
        restaurants.lockById(id).orElseThrow(() -> ApiException.notFound("Restaurant not found")).setActive(active);
    }
}
