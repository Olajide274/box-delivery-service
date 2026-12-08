package com.example.boxes.controller;

import com.example.boxes.dto.BatteryResponse;
import com.example.boxes.dto.BoxResponse;
import com.example.boxes.dto.CreateBoxRequest;
import com.example.boxes.dto.FieldProblem;
import com.example.boxes.dto.ItemResponse;
import com.example.boxes.dto.LoadBoxRequest;
import com.example.boxes.dto.LoadBoxResponse;
import com.example.boxes.dto.PageResponse;
import com.example.boxes.exception.InvalidRequestException;
import com.example.boxes.service.BoxService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/boxes")
public class BoxController {

    // paging limits (Question 24)
    static final int MIN_PAGE_SIZE = 1;
    static final int MAX_PAGE_SIZE = 100;

    private final BoxService service;

    public BoxController(BoxService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<BoxResponse> create(@Valid @RequestBody CreateBoxRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    /** Returns 200 (all loaded), 207 (some loaded) or 409 (none loaded). The service decides which. */
    @PostMapping("/{txref}/items")
    public ResponseEntity<LoadBoxResponse> load(@PathVariable("txref") String txref,
                                                @Valid @RequestBody LoadBoxRequest request) {
        LoadBoxResponse response = service.load(txref, request);
        return ResponseEntity.status(response.status()).body(response);
    }

    @GetMapping("/{txref}/items")
    public PageResponse<ItemResponse> items(@PathVariable("txref") String txref,
                                            @RequestParam(name = "page", defaultValue = "0") int page,
                                            @RequestParam(name = "size", defaultValue = "20") int size) {
        checkPaging(page, size);
        return service.items(txref, page, size);
    }

    @GetMapping("/available")
    public PageResponse<BoxResponse> available(@RequestParam(name = "page", defaultValue = "0") int page,
                                               @RequestParam(name = "size", defaultValue = "20") int size) {
        checkPaging(page, size);
        return service.available(page, size);
    }

    @GetMapping("/{txref}/battery")
    public BatteryResponse battery(@PathVariable("txref") String txref) {
        return service.battery(txref);
    }

    /** Values outside the limits are rejected, never silently changed (Questions 5 and 24). */
    private static void checkPaging(int page, int size) {
        List<FieldProblem> problems = new ArrayList<>();
        if (page < 0) {
            problems.add(new FieldProblem("page", "page must be 0 or higher. Example: ?page=0&size=20."));
        }
        if (size < MIN_PAGE_SIZE || size > MAX_PAGE_SIZE) {
            problems.add(new FieldProblem("size",
                    "size must be between " + MIN_PAGE_SIZE + " and " + MAX_PAGE_SIZE + ". Example: ?page=0&size=20."));
        }
        if (!problems.isEmpty()) {
            throw new InvalidRequestException(problems);
        }
    }
}
