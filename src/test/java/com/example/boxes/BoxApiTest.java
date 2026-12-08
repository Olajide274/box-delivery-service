package com.example.boxes;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the real running API over HTTP. All tests share one in-memory database,
 * so every test creates its own boxes with a unique txref and never depends on another test.
 * The preloaded boxes are only used where a request is rejected, so they are never changed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BoxApiTest {

    private static final AtomicInteger COUNTER = new AtomicInteger();

    @Value("${local.server.port}")
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    record Reply(int status, String body) {}

    // ---------- creating boxes ----------

    @Test
    void createsABoxThatStartsAsIdle() throws Exception {
        Reply reply = post("/api/boxes", "{\"txref\":\"" + newTxref() + "\",\"weightLimit\":500,\"batteryCapacity\":80}");

        assertThat(reply.status()).isEqualTo(201);
        assertThat(reply.body()).contains("\"state\":\"IDLE\"", "\"currentWeight\":0,", "\"weightLimit\":500,");
    }

    @Test
    void rejectsADuplicateTxref() throws Exception {
        String txref = createBox("500", 80);

        Reply again = post("/api/boxes", "{\"txref\":\"" + txref + "\",\"weightLimit\":500,\"batteryCapacity\":80}");

        assertThat(again.status()).isEqualTo(409);
        assertThat(again.body()).contains("DUPLICATE_TXREF");
    }

    @Test
    void rejectsAStateSentByTheClient() throws Exception {
        Reply reply = post("/api/boxes",
                "{\"txref\":\"" + newTxref() + "\",\"weightLimit\":500,\"batteryCapacity\":80,\"state\":\"LOADED\"}");

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("\"field\":\"state\"", "cannot be set by the client");
    }

    @Test
    void reportsEveryValidationProblemInOneResponse() throws Exception {
        Reply reply = post("/api/boxes", "{\"txref\":\"bad txref!\",\"weightLimit\":600,\"batteryCapacity\":150}");

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("3 problems", "\"field\":\"txref\"",
                "\"field\":\"weightLimit\"", "\"field\":\"batteryCapacity\"");
    }

    @Test
    void rejectsABatteryThatIsNotAWholeNumber() throws Exception {
        String body = "{\"txref\":\"" + newTxref() + "\",\"weightLimit\":500,\"batteryCapacity\":";

        assertThat(post("/api/boxes", body + "50.5}").status()).isEqualTo(400);
        assertThat(post("/api/boxes", body + "\"abc\"}").status()).isEqualTo(400);
        assertThat(post("/api/boxes", body + "-5}").status()).isEqualTo(400);
        assertThat(post("/api/boxes", body + "101}").status()).isEqualTo(400);
        assertThat(post("/api/boxes", body + "0}").status()).isEqualTo(201); // 0 is allowed
    }

    // ---------- loading ----------

    @Test
    void loadsItemsAndMovesTheBoxToLoading() throws Exception {
        String box = createBox("500", 80);

        Reply reply = load(box, item("med-kit_1", "200", "MED_01"));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body()).contains("\"state\":\"LOADING\"", "\"currentWeight\":200,", "\"remainingCapacity\":300,");
    }

    @Test
    void movesToLoadedWhenExactlyAtTheLimitEvenWithDecimals() throws Exception {
        // 150.25 + 150.25 = 300.50, and the limit is 300.5: equal by value, not by scale
        String box = createBox("300.5", 80);

        Reply reply = load(box, item("part-a", "150.25", "PART_A"), item("part-b", "150.25", "PART_B"));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body()).contains("\"state\":\"LOADED\"", "\"currentWeight\":300.5,", "\"remainingCapacity\":0");
    }

    @Test
    void skipsAnItemThatDoesNotFitAndStillLoadsTheNextOne() throws Exception {
        String box = createBox("500", 80);
        load(box, item("base", "300", "BASE_1")); // 300 of 500 used

        Reply reply = load(box,
                item("item-a", "150", "ITEM_A"),   // fits: 450
                item("item-b", "100", "ITEM_B"),   // would reach 550: rejected
                item("item-c", "40", "ITEM_C"));   // fits: 490

        assertThat(reply.status()).isEqualTo(207);
        String addedPart = reply.body().substring(reply.body().indexOf("\"added\""), reply.body().indexOf("\"rejected\""));
        String rejectedPart = reply.body().substring(reply.body().indexOf("\"rejected\""));
        assertThat(addedPart).contains("item-a", "item-c").doesNotContain("item-b");
        assertThat(rejectedPart).contains("item-b", "only 50gr of space is left");
        assertThat(reply.body()).contains("\"state\":\"LOADING\"", "\"currentWeight\":490,");
    }

    @Test
    void returns409AndChangesNothingWhenNoItemFits() throws Exception {
        String box = createBox("100", 80);

        Reply reply = load(box, item("too-big", "150", "BIG_1"));

        assertThat(reply.status()).isEqualTo(409);
        assertThat(reply.body()).contains("NO_ITEMS_LOADED", "\"state\":\"IDLE\"", "\"added\":[]", "too-big");
    }

    @Test
    void rejectsTheWholeRequestWhenAnyItemIsInvalidAndLoadsNothing() throws Exception {
        String box = createBox("500", 80);

        Reply reply = load(box,
                item("ok-item", "10", "OK_1"),
                item("fine-name", "10", "lower"),    // bad code
                item("bad name", "10", "OK_3"));     // bad name

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("items[1].code", "items[2].name");
        // the valid first item must NOT have been loaded
        assertThat(intAfter(get("/api/boxes/" + box + "/items").body(), "totalElements")).isZero();
    }

    @Test
    void rejectsAnItemHeavierThanAnyBoxCanCarry() throws Exception {
        String box = createBox("500", 80);

        Reply reply = load(box, item("huge", "600", "HUGE_1"));

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).contains("items[0].weight");
    }

    @Test
    void blocksLoadingBelow25PercentBatteryButAllowsExactly25() throws Exception {
        String low = createBox("500", 24);
        String exact = createBox("500", 25);

        Reply blocked = load(low, item("x", "10", "X_1"));
        Reply allowed = load(exact, item("x", "10", "X_1"));

        assertThat(blocked.status()).isEqualTo(409);
        assertThat(blocked.body()).contains("BATTERY_TOO_LOW");
        assertThat(allowed.status()).isEqualTo(200);
    }

    @Test
    void blocksLoadingABoxThatIsNotIdleOrLoading() throws Exception {
        // BOX-0006 is preloaded as DELIVERING; the request is rejected so nothing changes
        Reply reply = load("BOX-0006", item("x", "10", "X_1"));

        assertThat(reply.status()).isEqualTo(409);
        assertThat(reply.body()).contains("BOX_STATE_NOT_LOADABLE", "DELIVERING");
    }

    @Test
    void returns404ForAnUnknownBox() throws Exception {
        assertThat(load("NOPE-1", item("x", "10", "X_1")).status()).isEqualTo(404);
        Reply reply = get("/api/boxes/NOPE-1/battery");
        assertThat(reply.status()).isEqualTo(404);
        assertThat(reply.body()).contains("BOX_NOT_FOUND");
    }

    // ---------- reading ----------

    @Test
    void listsOnlyBoxesThatCanBeLoaded() throws Exception {
        String ok = createBox("500", 25);
        String lowBattery = createBox("500", 24);
        String full = createBox("10", 80);
        load(full, item("fills-it", "10", "FILL_1"));

        Reply reply = get("/api/boxes/available?size=100");

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body()).contains("\"txref\":\"" + ok + "\"");
        assertThat(reply.body()).doesNotContain("\"txref\":\"" + lowBattery + "\"");
        assertThat(reply.body()).doesNotContain("\"txref\":\"" + full + "\"");
        // preloaded boxes that must never appear: low battery, loaded, delivering, delivered, returning
        assertThat(reply.body()).doesNotContain("BOX-0003", "BOX-0005", "BOX-0006", "BOX-0007", "BOX-0008");
    }

    @Test
    void listsItemsInTheOrderTheyWereLoadedAndAnEmptyBoxIsNotAnError() throws Exception {
        String box = createBox("500", 80);

        Reply empty = get("/api/boxes/" + box + "/items");
        assertThat(empty.status()).isEqualTo(200);
        assertThat(empty.body()).contains("\"content\":[]", "\"totalElements\":0", "no items loaded yet");

        load(box, item("first", "10", "FIRST_1"), item("second", "10", "SECOND_1"));
        Reply filled = get("/api/boxes/" + box + "/items");
        assertThat(filled.body().indexOf("first")).isLessThan(filled.body().indexOf("second"));
        assertThat(intAfter(filled.body(), "totalElements")).isEqualTo(2);
    }

    @Test
    void reportsTheBatteryLevel() throws Exception {
        String box = createBox("500", 64);

        Reply reply = get("/api/boxes/" + box + "/battery");

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body()).contains("\"batteryCapacity\":64");
    }

    @Test
    void rejectsPagingValuesOutsideTheLimits() throws Exception {
        assertThat(get("/api/boxes/available?size=0").status()).isEqualTo(400);
        assertThat(get("/api/boxes/available?size=101").status()).isEqualTo(400);
        assertThat(get("/api/boxes/available?page=-1").status()).isEqualTo(400);
        assertThat(get("/api/boxes/available?size=abc").status()).isEqualTo(400);
        assertThat(get("/api/boxes/BOX-0001/items?size=101").status()).isEqualTo(400);
        assertThat(get("/api/boxes/available?size=100").status()).isEqualTo(200);
    }

    @Test
    void usesTheSameErrorShapeForAnUnknownUrl() throws Exception {
        Reply reply = get("/api/nothing-here");

        assertThat(reply.status()).isEqualTo(404);
        assertThat(reply.body()).contains("ENDPOINT_NOT_FOUND");
    }

    // ---------- the box lock ----------

    @Test
    void neverExceedsTheWeightLimitWhenManyClientsLoadTheSameBoxAtOnce() throws Exception {
        String box = createBox("500", 90);
        int clients = 10; // each sends 100gr, so at most 5 can fit
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Reply>> futures = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            String item = item("c-" + i, "100", "C_" + i);
            futures.add(pool.submit(() -> {
                start.await();               // all clients fire at the same moment
                return load(box, item);
            }));
        }
        start.countDown();

        int accepted = 0;
        for (Future<Reply> future : futures) {
            if (future.get(30, TimeUnit.SECONDS).status() == 200) {
                accepted++;
            }
        }
        pool.shutdown();

        int stored = intAfter(get("/api/boxes/" + box + "/items").body(), "totalElements");
        assertThat(stored).isLessThanOrEqualTo(5);   // the 500gr limit was never broken
        assertThat(stored).isEqualTo(accepted);      // every accepted item is stored, nothing is lost
        assertThat(accepted).isGreaterThan(0);
    }

    // ---------- helpers ----------

    private static String newTxref() {
        return "T" + COUNTER.incrementAndGet();
    }

    private String createBox(String limit, int battery) throws Exception {
        String txref = newTxref();
        Reply reply = post("/api/boxes",
                "{\"txref\":\"" + txref + "\",\"weightLimit\":" + limit + ",\"batteryCapacity\":" + battery + "}");
        assertThat(reply.status()).as(reply.body()).isEqualTo(201);
        return txref;
    }

    private static String item(String name, String weight, String code) {
        return "{\"name\":\"" + name + "\",\"weight\":" + weight + ",\"code\":\"" + code + "\"}";
    }

    private Reply load(String txref, String... items) throws Exception {
        return post("/api/boxes/" + txref + "/items", "{\"items\":[" + String.join(",", items) + "]}");
    }

    private Reply get(String path) throws Exception {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET());
    }

    private Reply post(String path, String json) throws Exception {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    private Reply send(HttpRequest.Builder request) throws Exception {
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), response.body());
    }

    private static int intAfter(String body, String key) {
        Matcher matcher = Pattern.compile("\"" + key + "\":(\\d+)").matcher(body);
        assertThat(matcher.find()).as("'%s' in %s", key, body).isTrue();
        return Integer.parseInt(matcher.group(1));
    }
}
