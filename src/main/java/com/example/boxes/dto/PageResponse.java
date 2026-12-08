package com.example.boxes.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/** One page of a list. The message is only present when there is something to tell the client. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        String message) {
}
