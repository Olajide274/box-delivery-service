package com.example.boxes.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "boxes")
public class Box {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // unique at database level too, so the rule holds even if two requests arrive together
    @Column(nullable = false, unique = true, length = 20)
    private String txref;

    // grams, 1.00 to 500.00 (max 5 digits, 2 after the decimal point)
    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal weightLimit;

    // percentage, 0 to 100
    @Column(nullable = false)
    private int batteryCapacity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BoxState state = BoxState.IDLE;

    // items are returned in the order they were loaded
    @OneToMany(mappedBy = "box", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<Item> items = new ArrayList<>();

    /** The weight is never stored. It is always the sum of the items inside. */
    public BigDecimal currentWeight() {
        return items.stream()
                .map(Item::getWeight)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Keeps both sides of the relationship in step. */
    public void addItem(Item item) {
        items.add(item);
        item.setBox(this);
    }

    public Long getId() { return id; }

    public String getTxref() { return txref; }
    public void setTxref(String txref) { this.txref = txref; }

    public BigDecimal getWeightLimit() { return weightLimit; }
    public void setWeightLimit(BigDecimal weightLimit) { this.weightLimit = weightLimit; }

    public int getBatteryCapacity() { return batteryCapacity; }
    public void setBatteryCapacity(int batteryCapacity) { this.batteryCapacity = batteryCapacity; }

    public BoxState getState() { return state; }
    public void setState(BoxState state) { this.state = state; }

    public List<Item> getItems() { return items; }
}
