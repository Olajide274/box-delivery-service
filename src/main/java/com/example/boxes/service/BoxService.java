package com.example.boxes.service;

import com.example.boxes.dto.BatteryResponse;
import com.example.boxes.dto.BoxResponse;
import com.example.boxes.dto.CreateBoxRequest;
import com.example.boxes.dto.ItemRequest;
import com.example.boxes.dto.ItemResponse;
import com.example.boxes.dto.LoadBoxRequest;
import com.example.boxes.dto.LoadBoxResponse;
import com.example.boxes.dto.PageResponse;
import com.example.boxes.dto.RejectedItemResponse;
import com.example.boxes.exception.BoxNotFoundException;
import com.example.boxes.exception.BoxNotLoadableException;
import com.example.boxes.exception.DuplicateBoxException;
import com.example.boxes.model.Box;
import com.example.boxes.model.BoxState;
import com.example.boxes.model.Item;
import com.example.boxes.repository.BoxRepository;
import com.example.boxes.repository.ItemRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Service
public class BoxService {

    /** Loading is blocked below this battery level. Exactly 25 is allowed (Question 7). */
    static final int MIN_BATTERY_FOR_LOADING = 25;

    /** Only a box waiting or already being loaded can receive items (Question 6). */
    static final Set<BoxState> LOADABLE_STATES = EnumSet.of(BoxState.IDLE, BoxState.LOADING);

    private final BoxRepository boxRepository;
    private final ItemRepository itemRepository;

    public BoxService(BoxRepository boxRepository, ItemRepository itemRepository) {
        this.boxRepository = boxRepository;
        this.itemRepository = itemRepository;
    }

    @Transactional
    public BoxResponse create(CreateBoxRequest request) {
        if (boxRepository.existsByTxref(request.txref())) {
            throw new DuplicateBoxException(request.txref());
        }

        Box box = new Box();
        box.setTxref(request.txref());
        box.setWeightLimit(request.weightLimit());
        // validation already guaranteed a whole number from 0 to 100
        box.setBatteryCapacity(request.batteryCapacity().intValueExact());
        box.setState(BoxState.IDLE); // the client can never choose the state (Question 14)

        try {
            boxRepository.saveAndFlush(box);
        } catch (DataIntegrityViolationException e) {
            // two requests with the same txref arrived together; the database constraint caught it
            throw new DuplicateBoxException(request.txref());
        }
        return toResponse(box);
    }

    @Transactional(readOnly = true)
    public BatteryResponse battery(String txref) {
        Box box = findBox(txref);
        return new BatteryResponse(box.getTxref(), box.getBatteryCapacity());
    }

    @Transactional(readOnly = true)
    public PageResponse<ItemResponse> items(String txref, int page, int size) {
        Box box = findBox(txref);
        Page<Item> result = itemRepository.findByBoxIdOrderByIdAsc(box.getId(), PageRequest.of(page, size));

        List<ItemResponse> content = result.getContent().stream()
                .map(item -> new ItemResponse(item.getName(), item.getWeight(), item.getCode()))
                .toList();

        // an empty box is a normal situation, not an error (Question 20)
        String message = result.getTotalElements() == 0 ? "This box has no items loaded yet." : null;
        return new PageResponse<>(content, page, size, result.getTotalElements(), result.getTotalPages(), message);
    }

    @Transactional(readOnly = true)
    public PageResponse<BoxResponse> available(int page, int size) {
        Page<Box> result = boxRepository.findAvailableForLoading(
                LOADABLE_STATES, MIN_BATTERY_FOR_LOADING, PageRequest.of(page, size));

        List<BoxResponse> content = result.getContent().stream().map(this::toResponse).toList();

        String message = result.getTotalElements() == 0 ? "No boxes are available for loading right now." : null;
        return new PageResponse<>(content, page, size, result.getTotalElements(), result.getTotalPages(), message);
    }

    private Box findBox(String txref) {
        return boxRepository.findByTxref(txref).orElseThrow(() -> new BoxNotFoundException(txref));
    }

    private BoxResponse toResponse(Box box) {
        BigDecimal current = box.currentWeight();
        return new BoxResponse(
                box.getTxref(),
                box.getState(),
                box.getWeightLimit(),
                current,
                box.getWeightLimit().subtract(current),
                box.getBatteryCapacity());
    }
}
