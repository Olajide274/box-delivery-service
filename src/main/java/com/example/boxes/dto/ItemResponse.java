package com.example.boxes.dto;

import java.math.BigDecimal;

public record ItemResponse(String name, BigDecimal weight, String code) {

    public ItemResponse {
        weight = Weights.plain(weight);
    }
}
