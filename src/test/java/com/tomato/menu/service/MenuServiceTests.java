package com.tomato.menu.service;
import com.tomato.restaurant.service.RestaurantService;
import com.tomato.menu.entity.MenuItem;
import com.tomato.menu.repository.MenuItemRepository;

import com.tomato.common.exception.ApiException;
import com.tomato.menu.dto.MenuDtos.ItemRequest;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MenuServiceTests {
    final RestaurantService restaurants=mock(RestaurantService.class);
    final MenuItemRepository items=mock(MenuItemRepository.class);
    final MenuService service=new MenuService(restaurants,items);
    final UUID user=UUID.randomUUID(), restaurantId=UUID.randomUUID(), itemId=UUID.randomUUID();
    final RestaurantProfile restaurant=mock(RestaurantProfile.class);
    final ItemRequest request=new ItemRequest("Dosa","Crisp",new BigDecimal("12.50"),null,true,"Breakfast");

    @Test void createsOwnedItem() {
        when(restaurants.requireOwned(user)).thenReturn(restaurant);
        when(restaurant.getId()).thenReturn(restaurantId);
        when(items.save(any())).thenAnswer(i -> i.getArgument(0));
        var result=service.create(user,request);
        assertThat(result.restaurantId()).isEqualTo(restaurantId);
        assertThat(result.name()).isEqualTo("Dosa");
        assertThat(result.price()).isEqualByComparingTo("12.50");
    }
    @Test void updateAndDeactivateRequireOwnership() {
        when(restaurants.requireOwned(user)).thenReturn(restaurant);
        when(restaurant.getId()).thenReturn(restaurantId);
        when(items.findByIdAndRestaurant_Id(itemId,restaurantId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update(user,itemId,request)).isInstanceOfSatisfying(ApiException.class,
            e -> assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.deactivate(user,itemId)).isInstanceOf(ApiException.class);
    }
    @Test void inactiveRestaurantIsHiddenFromCustomers() {
        when(restaurants.findActive(restaurantId)).thenReturn(Optional.empty());
        when(restaurant.isActive()).thenReturn(false);
        assertThatThrownBy(() -> service.publicMenu(restaurantId)).isInstanceOf(ApiException.class);
        verifyNoInteractions(items);
    }
    @Test void deactivationPreservesTheItem() {
        when(restaurants.requireOwned(user)).thenReturn(restaurant);
        when(restaurant.getId()).thenReturn(restaurantId);
        MenuItem item=mock(MenuItem.class);
        when(items.findByIdAndRestaurant_Id(itemId,restaurantId)).thenReturn(Optional.of(item));
        service.deactivate(user,itemId);
        verify(item).deactivate();
        verify(items,never()).delete(any());
    }
}
