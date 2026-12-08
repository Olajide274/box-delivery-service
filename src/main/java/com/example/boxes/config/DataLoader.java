package com.example.boxes.config;

import com.example.boxes.model.Box;
import com.example.boxes.model.BoxState;
import com.example.boxes.model.Item;
import com.example.boxes.repository.BoxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Loads the demo data at startup, so every rule can be tried straight away.
 * The states DELIVERING, DELIVERED and RETURNING exist only here, because
 * communication with the physical box is out of scope.
 * Each box's state matches its contents: LOADING is below its limit, LOADED is exactly at it.
 */
@Component
public class DataLoader implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataLoader.class);

    private final BoxRepository boxRepository;

    public DataLoader(BoxRepository boxRepository) {
        this.boxRepository = boxRepository;
    }

    @Override
    public void run(String... args) {
        if (boxRepository.count() > 0) {
            return; // already loaded
        }

        seed("BOX-0001", "500", 100, BoxState.IDLE);                      // healthy and empty
        seed("BOX-0002", "300", 25, BoxState.IDLE);                       // exactly at the 25% threshold: can be loaded
        seed("BOX-0003", "500", 20, BoxState.IDLE);                       // below 25%: cannot be loaded
        seed("BOX-0004", "500", 80, BoxState.LOADING,                     // partly loaded: 200 of 500
                item("med-kit", "120", "MED_01"),
                item("bandage-pack", "80", "BAND_01"));
        seed("BOX-0005", "500", 90, BoxState.LOADED,                      // exactly full: 500 of 500
                item("water-pack", "250", "WATER_01"),
                item("food-pack", "150", "FOOD_01"),
                item("blanket", "100", "BLANKET_01"));
        seed("BOX-0006", "500", 70, BoxState.DELIVERING,                  // on its way: cannot be loaded
                item("vaccine-cooler", "200", "VAC_01"));
        seed("BOX-0007", "500", 60, BoxState.DELIVERED);                  // delivered: cannot be loaded
        seed("BOX-0008", "500", 50, BoxState.RETURNING);                  // coming back: cannot be loaded

        log.info("Preloaded {} boxes", boxRepository.count());
    }

    private void seed(String txref, String weightLimit, int battery, BoxState state, Item... items) {
        Box box = new Box();
        box.setTxref(txref);
        box.setWeightLimit(new BigDecimal(weightLimit));
        box.setBatteryCapacity(battery);
        box.setState(state);
        for (Item item : items) {
            box.addItem(item);
        }
        boxRepository.save(box);
    }

    private static Item item(String name, String weight, String code) {
        Item item = new Item();
        item.setName(name);
        item.setWeight(new BigDecimal(weight));
        item.setCode(code);
        return item;
    }
}
