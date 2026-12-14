package com.innowise.orderservice.service;

import com.innowise.orderservice.dto.ItemRequest;
import com.innowise.orderservice.dto.ItemResponse;
import com.innowise.orderservice.entity.Item;
import com.innowise.orderservice.exception.ItemNotFoundException;
import com.innowise.orderservice.mapper.ItemMapper;
import com.innowise.orderservice.repository.ItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ItemServiceTest {

    @Mock
    private ItemRepository itemRepository;

    private final ItemMapper itemMapper = Mappers.getMapper(ItemMapper.class);

    private ItemService itemService;

    @BeforeEach
    void setUp() {
        itemService = new ItemService(itemRepository, itemMapper);
    }

    @Test
    void createItemSavesNameAndPrice() {
        when(itemRepository.save(any(Item.class))).thenAnswer(inv -> {
            Item item = inv.getArgument(0);
            item.setId(1L);
            return item;
        });

        ItemResponse response = itemService.createItem(new ItemRequest("Laptop", new BigDecimal("999.99")));

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.name()).isEqualTo("Laptop");
        assertThat(response.price()).isEqualByComparingTo("999.99");
    }

    @Test
    void findAllMapsPage() {
        PageRequest pageable = PageRequest.of(0, 10);
        when(itemRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(item(1L, "Laptop", "10.00")), pageable, 1));

        Page<ItemResponse> page = itemService.findAll(pageable);

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().getFirst().name()).isEqualTo("Laptop");
    }

    @Test
    void updateItemChangesNameAndPrice() {
        Item existing = item(1L, "Laptop", "10.00");
        when(itemRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(itemRepository.saveAndFlush(existing)).thenReturn(existing);

        ItemResponse response = itemService.updateItem(1L, new ItemRequest("Gaming laptop", new BigDecimal("15.50")));

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.name()).isEqualTo("Gaming laptop");
        assertThat(response.price()).isEqualByComparingTo("15.50");
    }

    @Test
    void updateUnknownItemFails() {
        when(itemRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> itemService.updateItem(5L, new ItemRequest("X", BigDecimal.ONE)))
                .isInstanceOf(ItemNotFoundException.class);
    }

    @Test
    void deleteItemDeletesAndFlushes() {
        Item existing = item(1L, "Laptop", "10.00");
        when(itemRepository.findById(1L)).thenReturn(Optional.of(existing));

        itemService.deleteItem(1L);

        verify(itemRepository).delete(existing);
        verify(itemRepository).flush();
    }

    @Test
    void deleteUnknownItemFails() {
        when(itemRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> itemService.deleteItem(5L)).isInstanceOf(ItemNotFoundException.class);
        verify(itemRepository, never()).delete(any());
    }

    static Item item(Long id, String name, String price) {
        Item item = new Item();
        item.setId(id);
        item.setName(name);
        item.setPrice(new BigDecimal(price));
        return item;
    }
}
