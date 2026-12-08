package com.example.boxes.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;

public record CreateBoxRequest(

        @NotNull(message = "txref is required. Example: BOX-0001.")
        @Pattern(regexp = "^[A-Z0-9_-]{1,20}$",
                message = "txref may only contain upper case letters, numbers, '-' and '_', and must be 1 to 20 characters. Example: BOX-0001.")
        String txref,

        @NotNull(message = "weightLimit is required. Example: 350.5.")
        @DecimalMin(value = "1.00", message = "weightLimit must be between 1.00 and 500.00 and have at most 2 decimal places. Example: 350.5.")
        @DecimalMax(value = "500.00", message = "weightLimit must be between 1.00 and 500.00 and have at most 2 decimal places. Example: 350.5.")
        @Digits(integer = 3, fraction = 2, message = "weightLimit must be between 1.00 and 500.00 and have at most 2 decimal places. Example: 350.5.")
        BigDecimal weightLimit,

        // BigDecimal (not int) so that 50.5 is rejected instead of being silently cut to 50
        @NotNull(message = "batteryCapacity is required. Example: 80.")
        @DecimalMin(value = "0", message = "batteryCapacity must be a whole number from 0 to 100. Example: 80.")
        @DecimalMax(value = "100", message = "batteryCapacity must be a whole number from 0 to 100. Example: 80.")
        @Digits(integer = 3, fraction = 0, message = "batteryCapacity must be a whole number from 0 to 100. Example: 80.")
        BigDecimal batteryCapacity) {
}
