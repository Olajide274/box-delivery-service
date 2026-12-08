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
import org.springframework.http.HttpStatus;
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

    /**
     * Loads items into a box. Input validation (400) has already happened before this runs.
     * The checks run in this order: box exists (404), state allows loading (409),
     * battery is enough (409), then each item against the space left.
     */
    @Transactional
    public LoadBoxResponse load(String txref, LoadBoxRequest request) {
        // locks the box: a second request for the same box waits here (Question 35)
        Box box = boxRepository.findByTxrefForLoading(txref)
                .orElseThrow(() -> new BoxNotFoundException(txref));

        if (!LOADABLE_STATES.contains(box.getState())) {
            throw new BoxNotLoadableException("BOX_STATE_NOT_LOADABLE",
                    "Box '" + txref + "' is in state " + box.getState() + " and cannot be loaded. "
                            + "Only boxes in state IDLE or LOADING can be loaded. "
                            + "Use GET /api/boxes/available to find a box that can be loaded.");
        }

        if (box.getBatteryCapacity() < MIN_BATTERY_FOR_LOADING) {
            throw new BoxNotLoadableException("BATTERY_TOO_LOW",
                    "Battery is " + box.getBatteryCapacity() + "%, which is below the "
                            + MIN_BATTERY_FOR_LOADING + "% minimum for loading. "
                            + "Charge the box to at least " + MIN_BATTERY_FOR_LOADING + "% and try again.");
        }

        BigDecimal limit = box.getWeightLimit();
        BigDecimal current = box.currentWeight();
        List<ItemResponse> added = new ArrayList<>();
        List<RejectedItemResponse> rejected = new ArrayList<>();

        // Items are checked in the order sent. Each one is checked against the space left
        // AFTER the earlier items in this request were added (Question 9).
        for (ItemRequest requested : request.items()) {
            BigDecimal remaining = limit.subtract(current);

            if (requested.weight().compareTo(remaining) <= 0) {
                Item item = new Item();
                item.setName(requested.name());
                item.setWeight(requested.weight());
                item.setCode(requested.code());
                box.addItem(item);
                current = current.add(requested.weight());
                added.add(new ItemResponse(requested.name(), requested.weight(), requested.code()));
            } else {
                rejected.add(new RejectedItemResponse(requested.name(), requested.weight(),
                        requested.code(), rejectionReason(requested.weight(), remaining)));
            }
        }

        // If nothing was added, the box is not touched at all (Question 18c).
        if (!added.isEmpty()) {
            // compareTo, not equals: 500 and 500.00 are the same weight
            box.setState(current.compareTo(limit) == 0 ? BoxState.LOADED : BoxState.LOADING);
            boxRepository.saveAndFlush(box);
        }

        BoxResponse summary = toResponse(box);
        int total = request.items().size();

        if (added.isEmpty()) {
            return new LoadBoxResponse(HttpStatus.CONFLICT.value(), "NO_ITEMS_LOADED",
                    noneFitMessage(total, txref),
                    summary, added, rejected);
        }
        if (rejected.isEmpty()) {
            return new LoadBoxResponse(HttpStatus.OK.value(), "ALL_ITEMS_LOADED",
                    allLoadedMessage(total, txref),
                    summary, added, rejected);
        }
        return new LoadBoxResponse(HttpStatus.MULTI_STATUS.value(), "SOME_ITEMS_REJECTED",
                someRejectedMessage(added.size(), total, rejected.size(), txref),
                summary, added, rejected);
    }

    private static String rejectionReason(BigDecimal weight, BigDecimal remaining) {
        if (remaining.signum() == 0) {
            return "The box is full. Wait until the box has been delivered, or load this item into another box.";
        }
        return "This item weighs " + plain(weight) + "gr but only " + plain(remaining)
                + "gr of space is left. Reduce the weight to " + plain(remaining)
                + "gr or less, or wait until the box has been delivered.";
    }

    private static String noneFitMessage(int total, String txref) {
        String start = total == 1 ? "The item does not fit" : "None of the " + total + " items fit";
        return start + " in box '" + txref + "'. See 'rejected' for the reason"
                + (total == 1 ? "." : " for each item.");
    }

    private static String allLoadedMessage(int total, String txref) {
        return total == 1
                ? "The item was loaded into box '" + txref + "'."
                : "All " + total + " items were loaded into box '" + txref + "'.";
    }

    private static String someRejectedMessage(int added, int total, int rejected, String txref) {
        return added + " of " + total + " items were loaded into box '" + txref + "'. "
                + count(rejected) + " did not fit. See 'rejected' for the reason for each one.";
    }

    private static String count(int n) {
        return n == 1 ? "1 item" : n + " items";
    }

    /** 500.00 becomes "500". toPlainString avoids scientific notation such as 5E+2. */
    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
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
