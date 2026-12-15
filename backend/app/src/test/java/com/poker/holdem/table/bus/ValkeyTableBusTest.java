package com.poker.holdem.table.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poker.holdem.support.SharedValkey;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Two servers' buses on one Valkey: requests and replies, table changes, socket tickets. */
@Testcontainers(disabledWithoutDocker = true)
class ValkeyTableBusTest {

    private ValkeyTableBus a;
    private ValkeyTableBus b;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        a = new ValkeyTableBus(SharedValkey.url(), "a-" + suffix);
        b = new ValkeyTableBus(SharedValkey.url(), "b-" + suffix);
    }

    @AfterEach
    void tearDown() {
        a.close();
        b.close();
    }

    @Test
    void aRequestReachesTheOtherServerAndItsReplyComesBack() {
        a.onRequest(request -> BusReply.ok(request.id(), "{\"seen\":\"" + request.op() + "\"}"));
        String aNode = nodeOf(a);
        BusRequest request = new BusRequest("r1", nodeOf(b), 7, BusRequest.Op.STATE, UUID.randomUUID().toString(),
                null, null, null);

        BusReply reply = b.send(aNode, request, Duration.ofSeconds(5)).join();

        assertThat(reply).isEqualTo(BusReply.ok("r1", "{\"seen\":\"STATE\"}"));
    }

    @Test
    void aRequestWhoseHandlerThrowsIsStillAnswered() {
        a.onRequest(request -> {
            throw new IllegalStateException("boom");
        });
        BusRequest request = new BusRequest("r3", nodeOf(b), 7, BusRequest.Op.STATE, UUID.randomUUID().toString(),
                null, null, null);

        long started = System.nanoTime();
        BusReply reply = b.send(nodeOf(a), request, Duration.ofSeconds(5)).join();

        assertThat(reply.error()).isEqualTo(BusReply.Error.MOVED);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).as("not left to time out")
                .isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void aRequestToAServerThatIsNotThereFailsAtOnce() {
        BusRequest request = new BusRequest("r2", nodeOf(b), 7, BusRequest.Op.STATE, UUID.randomUUID().toString(),
                null, null, null);
        assertThatThrownBy(() -> b.send("nobody", request, Duration.ofSeconds(5)).join())
                .hasMessageContaining("not listening");
    }

    @Test
    void tableChangesReachEveryServerWatchingTheTable() throws Exception {
        List<String> got = new CopyOnWriteArrayList<>();
        TableBus.Subscription subscription = b.subscribe(42, got::add);
        awaitSubscribed();

        a.publish(42, "one");
        a.publish(43, "other table");
        a.publish(42, "two");
        await(() -> got.size() == 2);
        assertThat(got).containsExactly("one", "two");

        subscription.close();
        awaitSubscribed();
        a.publish(42, "three");
        Thread.sleep(200);
        assertThat(got).containsExactly("one", "two");
    }

    @Test
    void aTicketFromOneServerWorksOnceOnAnother() throws Exception {
        UUID user = UUID.randomUUID();
        a.putTicket("t-" + user, user, Duration.ofSeconds(30));
        assertThat(b.takeTicket("t-" + user)).contains(user);
        assertThat(b.takeTicket("t-" + user)).isEmpty();

        a.putTicket("short-" + user, user, Duration.ofMillis(100));
        Thread.sleep(300);
        assertThat(b.takeTicket("short-" + user)).isEmpty();
    }

    private static String nodeOf(ValkeyTableBus bus) {
        return bus == null ? null : bus.nodeId();
    }

    private static void awaitSubscribed() throws InterruptedException {
        Thread.sleep(100); // subscribing is asynchronous
    }

    private static void await(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < until) {
            Thread.sleep(10);
        }
    }
}
