package com.example.boxes.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;

public record ItemRequest(

        @NotNull(message = "name is required. Example: med-kit_1.")
        @Pattern(regexp = "^[A-Za-z0-9_-]{1,20}$",
                message = "name may only contain letters, numbers, '-' and '_', and must be 1 to 20 characters. Example: med-kit_1.")
        String name,

        @NotNull(message = "weight is required. Example: 12.5.")
        @DecimalMin(value = "1.00", message = "weight must be between 1.00 and 500.00 and have at most 2 decimal places. Example: 12.5.")
        @DecimalMax(value = "500.00", message = "weight must be between 1.00 and 500.00 and have at most 2 decimal places. Example: 12.5.")
        @Digits(integer = 3, fraction = 2, message = "weight must be between 1.00 and 500.00 and have at most 2 decimal places. Example: 12.5.")
        BigDecimal weight,

        @NotNull(message = "code is required. Example: MED_01.")
        @Pattern(regexp = "^[A-Z0-9_]{1,20}$",
                message = "code may only contain upper case letters, numbers and '_', and must be 1 to 20 characters. Example: MED_01.")
        String code) {
}
