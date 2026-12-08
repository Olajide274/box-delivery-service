package com.example.boxes.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record LoadBoxRequest(

        @NotNull(message = "items is required. Send a list with at least one item.")
        @Size(min = 1, max = 500, message = "items must contain between 1 and 500 items.")
        List<@NotNull(message = "An item in the list is empty. Remove it or fill it in.") @Valid ItemRequest> items) {
}
