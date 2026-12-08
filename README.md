# Box Delivery Service

A REST API (Java, Spring Boot) for managing delivery boxes: creating boxes,
loading them with items, and checking loaded items, battery level and which
boxes are available for loading. Talking to the physical box is out of scope.

All input and output is JSON.

## Requirements

- Java 25 (JDK)
- Nothing else. The Maven wrapper (`mvnw`) is included, so Maven does not need to be installed.
- Built with Spring Boot 4.2, Spring Data JPA and an in-memory H2 database (no setup needed).

## Build, run and test

Build (compiles, runs all tests, creates the jar):

    ./mvnw clean verify

Run (serves on http://localhost:8080):

    ./mvnw spring-boot:run

Or run the jar after building:

    java -jar target/boxes-0.0.1-SNAPSHOT.jar

Run only the tests:

    ./mvnw test

The 8 preloaded boxes (see below) are created automatically when the service starts.
Data is kept in memory, so it resets every time the service restarts.

H2 console (optional): http://localhost:8080/h2-console
JDBC URL `jdbc:h2:mem:boxesdb`, user `sa`, empty password.

## Endpoints

| Method | Path | What it does | Success |
|---|---|---|---|
| POST | `/api/boxes` | Create a box | 201 |
| POST | `/api/boxes/{txref}/items` | Load a box with items | 200, 207 or 409 (see Loading) |
| GET | `/api/boxes/{txref}/items?page=0&size=20` | Check the items loaded in a box | 200 |
| GET | `/api/boxes/available?page=0&size=20` | Boxes available for loading | 200 |
| GET | `/api/boxes/{txref}/battery` | Battery level of a box | 200 |

### Examples

Create a box:

    curl -X POST localhost:8080/api/boxes \
      -H "Content-Type: application/json" \
      -d '{"txref":"BOX-0100","weightLimit":350.5,"batteryCapacity":80}'

Load a box (one item fits, one is too heavy, one fits):

    curl -X POST localhost:8080/api/boxes/BOX-0001/items \
      -H "Content-Type: application/json" \
      -d '{"items":[
            {"name":"med-kit_1","weight":150,"code":"MED_01"},
            {"name":"heavy-crate","weight":400,"code":"CRATE_01"},
            {"name":"bandages","weight":40.5,"code":"BAND_01"}]}'

Check loaded items, available boxes and battery:

    curl localhost:8080/api/boxes/BOX-0004/items
    curl "localhost:8080/api/boxes/available?page=0&size=20"
    curl localhost:8080/api/boxes/BOX-0001/battery

Example load response (status 207, some items did not fit):

    {
      "status": 207,
      "code": "SOME_ITEMS_REJECTED",
      "message": "2 of 3 items were loaded into box 'BOX-0001'. 1 item did not fit. See 'rejected' for the reason for each one.",
      "box": { "txref": "BOX-0001", "state": "LOADING", "weightLimit": 500,
               "currentWeight": 190.5, "remainingCapacity": 309.5, "batteryCapacity": 100 },
      "added": [ { "name": "med-kit_1", "weight": 150, "code": "MED_01" },
                 { "name": "bandages", "weight": 40.5, "code": "BAND_01" } ],
      "rejected": [ { "name": "heavy-crate", "weight": 400, "code": "CRATE_01",
                      "reason": "This item weighs 400gr but only 350gr of space is left. Reduce the weight to 350gr or less, or wait until the box has been delivered." } ]
    }

## Preloaded data

Eight boxes are created at startup, one for each situation. Each box's state matches its contents.

| txref | Limit (gr) | State | Battery | Items inside | Shows |
|---|---|---|---|---|---|
| BOX-0001 | 500 | IDLE | 100% | none | healthy empty box |
| BOX-0002 | 300 | IDLE | 25% | none | exactly at the threshold, can be loaded |
| BOX-0003 | 500 | IDLE | 20% | none | below 25%, cannot be loaded |
| BOX-0004 | 500 | LOADING | 80% | 200gr (2 items) | partly loaded, still has space |
| BOX-0005 | 500 | LOADED | 90% | 500gr (3 items) | exactly full, cannot be loaded |
| BOX-0006 | 500 | DELIVERING | 70% | 200gr (1 item) | cannot be loaded |
| BOX-0007 | 500 | DELIVERED | 60% | none | cannot be loaded |
| BOX-0008 | 500 | RETURNING | 50% | none | cannot be loaded |

## Assumptions

The task says to make assumptions and show them. These are the decisions taken
where the task description is silent. Each one was a deliberate choice.

### Boxes
- A box has a `txref`, `weightLimit`, `batteryCapacity` and `state`.
- `txref` is unique, 1 to 20 characters, and may only contain upper case
  letters, numbers, `-` and `_` (example: `BOX-0001`). The task does not
  restrict its characters. This is an assumption, made because `txref` is used in URLs.
- `txref` identifies a box in all URLs. A duplicate `txref` returns 409. The
  rule is checked in the service and also enforced by a database unique constraint.
- `weightLimit` is in grams, from 1.00 to 500.00, with at most 2 decimal
  places. Each box has its own limit, and 500 is the highest allowed.
- `batteryCapacity` is a whole number from 0 to 100, sent by the client when
  the box is created, because reading the real battery is out of scope.
- A new box always starts as `IDLE`. The create request accepts only `txref`,
  `weightLimit` and `batteryCapacity`. Any other field (such as `state`) is
  rejected with 400, never silently ignored.
- There is no limit on how many boxes can be created.

### Items
- `name`: 1 to 20 characters. Letters, numbers, `-` and `_` only.
- `code`: 1 to 20 characters. Upper case letters, numbers and `_` only.
- `weight`: in grams, from 1.00 to 500.00 (the heaviest any box can carry),
  at most 2 decimal places. An item outside this range is invalid input (400),
  not a "does not fit" case, because no box could ever carry it.
- Weights are handled exactly with `BigDecimal`, so there are no rounding
  errors. Weights are returned in their shortest form (`500`, `350.5`, `12`).
- A load request holds 1 to 500 items. A box can never hold more than 500
  items because each weighs at least 1gr.

### Loading
- A box can be loaded only if its state is `IDLE` or `LOADING`.
- Loading is blocked when the battery is below 25%. Exactly 25% is allowed.
- The current weight of a box is never stored. It is always the sum of its items.
- Items in one request are checked in the order sent, each against the space
  left after the earlier items. An item that does not fit is skipped and
  reported as rejected, and the remaining items are still checked.
- State after a load request:
  - some items added, space left: `LOADING`
  - box exactly at its weight limit: `LOADED`
  - nothing added: state and contents unchanged
- Two requests for the same box are processed one after the other (the box is
  locked while loading), so the weight limit cannot be exceeded by concurrent
  requests. Requests for different boxes do not wait for each other. In the rare
  case that a box stays locked too long, the client gets 409 `BOX_BUSY` and can retry.
- A box is never reset to `IDLE` while it holds items.
- A box becomes `LOADED` only when it reaches its limit exactly. Marking a
  partly filled box as ready, unloading items and updating the battery are out
  of scope because the task does not ask for them. A `LOADING` box that is not
  full can only be completed by items that bring it exactly to its limit.
- The states `DELIVERING`, `DELIVERED` and `RETURNING` exist only in the
  preloaded data, because communication with the box is out of scope.

### Available boxes
A box is available for loading when all three are true:
1. its state is `IDLE` or `LOADING`
2. its battery is 25% or higher
3. its current weight is below its weight limit

If none is available, the response is 200 with an empty list and a message.

### Responses and errors
- Checks on a load request, in order:
  1. request body invalid (bad name, code, weight, or a missing field): 400,
     whole request rejected, every problem listed, nothing loaded
  2. box does not exist: 404
  3. box state is not `IDLE` or `LOADING`: 409
  4. battery below 25%: 409
  5. items checked one by one:
     - all fit: 200
     - some fit: 207 (Multi-Status), with `added` and `rejected` lists
     - none fit: 409, with the `rejected` list
- 207 is used for a mixed result so that a client sees from the status alone
  that something was left out. The body always lists what was added and rejected.
- Checking items on an existing box with no items returns 200 with an empty
  list, a total of 0 and a message. 404 means only "box does not exist".
- Every error has `status`, `code` and `message`. Validation errors (400) also
  have an `errors` list with one entry per problem (`field` and `message`).
  Error messages say what is wrong and what the client should do next.
- Value problems are all reported together. Problems in the JSON itself (an
  unknown field, text where a number belongs) are reported one at a time.

| Code | Status | Meaning |
|---|---|---|
| `VALIDATION_FAILED` | 400 | one or more values are invalid, see `errors` |
| `MALFORMED_JSON` | 400 | body missing, not JSON, or a value of the wrong type |
| `BOX_NOT_FOUND` | 404 | no box with this txref |
| `ENDPOINT_NOT_FOUND` | 404 | no endpoint at this URL |
| `METHOD_NOT_ALLOWED` | 405 | wrong HTTP method for this URL |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | body must be JSON |
| `DUPLICATE_TXREF` | 409 | a box with this txref already exists |
| `BOX_STATE_NOT_LOADABLE` | 409 | box state is not IDLE or LOADING |
| `BATTERY_TOO_LOW` | 409 | battery is below 25% |
| `NO_ITEMS_LOADED` | 409 | no item in the request fit |
| `BOX_BUSY` | 409 | the box is being loaded by another request, retry |
| `INTERNAL_ERROR` | 500 | unexpected error on our side |

Load results that are not errors: `ALL_ITEMS_LOADED` (200) and `SOME_ITEMS_REJECTED` (207).

### Paging
- The list endpoints (available boxes, loaded items) use `page` (starts at 0,
  default 0) and `size` (default 20, minimum 1, maximum 100).
- Values outside these limits are rejected with 400, never silently changed.
- Available boxes are sorted by `txref`. Loaded items are sorted by the order
  they were loaded.

## Design notes and known limits

- Layered structure: `controller`, `service`, `repository`, `model`, `dto`,
  `exception`, `config`. Business rules live in the service.
- Validation rules live on the request objects (DTOs), so entities are never
  exposed directly.
- No Lombok: getters and setters are written by hand, so nothing is hidden.
- Building each box's summary adds up its items. For a page of 100 boxes this
  means extra small queries. That is fine at this size; a join query would
  remove it if the number of boxes grew very large.
- Not included because the task does not ask for them: updating a battery,
  unloading items, moving a box through DELIVERING, DELIVERED and RETURNING,
  authentication, and a persistent database.
