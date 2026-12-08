package com.example.boxes.dto;

import java.math.BigDecimal;

/** Formats weights for responses: 500.00 becomes 500, 350.50 becomes 350.5. */
final class Weights {

    private Weights() {}

    static BigDecimal plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        // stripTrailingZeros() turns 500 into 5E+2, so we reset the scale to avoid scientific notation in JSON
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
