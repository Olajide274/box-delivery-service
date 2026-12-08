package com.example.boxes.dto;

import com.example.boxes.model.BoxState;

import java.math.BigDecimal;

public record BoxResponse(
        String txref,
        BoxState state,
        BigDecimal weightLimit,
        BigDecimal currentWeight,
        BigDecimal remainingCapacity,
        int batteryCapacity) {

    public BoxResponse {
        weightLimit = Weights.plain(weightLimit);
        currentWeight = Weights.plain(currentWeight);
        remainingCapacity = Weights.plain(remainingCapacity);
    }
}
