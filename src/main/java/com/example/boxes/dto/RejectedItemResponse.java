package com.example.boxes.dto;

import java.math.BigDecimal;

public record RejectedItemResponse(String name, BigDecimal weight, String code, String reason) {

    public RejectedItemResponse {
        weight = Weights.plain(weight);
    }
}
