package com.example.boxes.dto;

import java.util.List;

/** Result of a load request. Used for 200 (all added), 207 (some added) and 409 (none added). */
public record LoadBoxResponse(
        int status,
        String code,
        String message,
        BoxResponse box,
        List<ItemResponse> added,
        List<RejectedItemResponse> rejected) {
}
