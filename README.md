# Box Delivery Service

A REST API (Java, Spring Boot) for managing delivery boxes: creating boxes,
loading them with items, and checking items, battery and availability.
Communication with the physical box is out of scope.

## Assumptions

### Boxes
- A box has a `txref`, `weightLimit`, `batteryCapacity` and `state`.
- `txref` is unique, 1 to 20 characters, and may only contain upper case
  letters, numbers, `-` and `_` (example: `BOX-0001`). The PDF does not
  restrict its characters. We assume this because `txref` is used in URLs.
- `txref` identifies a box in all URLs. A duplicate `txref` returns 409.
- `weightLimit` is in grams, from 1.00 to 500.00, with at most 2 decimal
  places. Each box has its own limit, and 500 is the highest allowed.
- `batteryCapacity` is a whole number from 0 to 100, sent by the client,
  because reading the real battery is out of scope.
- A new box always starts as `IDLE`. The create request accepts only `txref`,
  `weightLimit` and `batteryCapacity`. Any other field (such as `state`) is
  rejected with 400.
- There is no limit on how many boxes can be created.

### Items
- `name`: 1 to 20 characters. Letters, numbers, `-` and `_` only.
- `code`: 1 to 20 characters. Upper case letters, numbers and `_` only.
- `weight`: in grams, minimum 1.00, at most 2 decimal places.
- Weights are handled exactly (`BigDecimal`), so there are no rounding errors.
- Weights in responses are shown in their shortest form, without trailing
  zeros (`500`, `350.5`, `12`). A client may send `500.00`, and it is
  returned as `500`.

### Loading
- A box can be loaded only if its state is `IDLE` or `LOADING`.
- Loading is blocked when the battery is below 25%. Exactly 25% is allowed.
- Items in one request are checked in the order sent, each against the space
  left after the earlier items. An item that does not fit is skipped and
  reported as rejected, and the remaining items are still checked.
- State after a load request:
  - some items added, space left: `LOADING`
  - box exactly at its weight limit: `LOADED`
  - nothing added: state and contents unchanged
- A box is never reset to `IDLE` while it holds items.
- A box becomes `LOADED` only when it reaches its limit exactly. Marking a
  partly filled box as ready, unloading, and updating the battery are out of
  scope because the PDF does not ask for them.
- A box that is `LOADING` and not yet full can only be completed by adding
  items that bring it exactly to its limit.
- The states `DELIVERING`, `DELIVERED` and `RETURNING` exist only in the
  preloaded data, because box communication is out of scope.

### Available boxes
A box is available for loading when all three are true:
1. its state is `IDLE` or `LOADING`
2. its battery is 25% or higher
3. its current weight is below its weight limit

### Responses and errors
- Load request checks, in order:
  1. box does not exist: 404
  2. any item invalid (bad name, code or weight): 400, whole request
     rejected, all problems listed, nothing loaded
  3. box state is not `IDLE` or `LOADING`: 409
  4. battery below 25%: 409
  5. items checked one by one:
     - all fit: 200
     - some fit: 207 (Multi-Status), with `added` and `rejected` lists
     - none fit: 409, with the `rejected` list
- Checking items on an existing box with no items returns 200 with an empty
  list, a total of 0 and a message. 404 means only "box does not exist".
- Every error has `status`, `code` and `message`. Validation errors (400) also
  have an `errors` list with one entry per problem (field and message).
- Error messages say what is wrong and what the client should do next.

### Paging
- The list endpoints (available boxes, loaded items) use `page` (starts at 0,
  default 0) and `size` (default 20, minimum 1, maximum 100).
- Values outside these limits are rejected with 400, never silently changed.
- Available boxes are sorted by `txref`. Loaded items are sorted by the order
  they were loaded.

### Preloaded data
Eight boxes are created at startup, one for each situation:

| txref | State | Battery | Shows |
|---|---|---|---|
| BOX-0001 | IDLE | 100% | healthy empty box |
| BOX-0002 | IDLE | 25% | exactly at the threshold, can be loaded |
| BOX-0003 | IDLE | 20% | below 25%, cannot be loaded |
| BOX-0004 | LOADING | 80% | partly loaded, still has space |
| BOX-0005 | LOADED | 90% | full, cannot be loaded |
| BOX-0006 | DELIVERING | 70% | cannot be loaded |
| BOX-0007 | DELIVERED | 60% | cannot be loaded |
| BOX-0008 | RETURNING | 50% | cannot be loaded |
