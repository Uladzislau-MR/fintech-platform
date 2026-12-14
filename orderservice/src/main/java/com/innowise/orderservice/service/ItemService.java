package com.innowise.orderservice.service;

import com.innowise.orderservice.dto.ItemRequest;
import com.innowise.orderservice.dto.ItemResponse;
import com.innowise.orderservice.entity.Item;
import com.innowise.orderservice.exception.ItemNotFoundException;
import com.innowise.orderservice.mapper.ItemMapper;
import com.innowise.orderservice.repository.ItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ItemService {

    private final ItemRepository itemRepository;
    private final ItemMapper itemMapper;

    @Transactional
    public ItemResponse createItem(ItemRequest request) {
        Item saved = itemRepository.save(itemMapper.toEntity(request));
        return itemMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public Page<ItemResponse> findAll(Pageable pageable) {
        return itemRepository.findAll(pageable).map(itemMapper::toResponse);
    }

    /**
     * Changing the price does not change existing orders: their total price was fixed when they were placed.
     */
    @Transactional
    public ItemResponse updateItem(Long id, ItemRequest request) {
        Item item = itemRepository.findById(id).orElseThrow(() -> new ItemNotFoundException(id));
        itemMapper.update(request, item);
        return itemMapper.toResponse(itemRepository.saveAndFlush(item));
    }

    /**
     * An item that is part of an order cannot be deleted: the foreign key fails and the client gets 409.
     */
    @Transactional
    public void deleteItem(Long id) {
        Item item = itemRepository.findById(id).orElseThrow(() -> new ItemNotFoundException(id));
        itemRepository.delete(item);
        itemRepository.flush();
    }
}
