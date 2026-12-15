package com.poker.holdem.table;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.poker.holdem.table.TableLeases.Cluster;
import org.junit.jupiter.api.Test;

class TableClaimerTest {

    @Test
    void fairShareSpreadsTheTablesEvenlyRoundingUp() {
        assertEquals(10, new Cluster(1, 10).fairShare());
        assertEquals(5, new Cluster(2, 10).fairShare());
        assertEquals(4, new Cluster(3, 10).fairShare());
        assertEquals(7, new Cluster(0, 7).fairShare(), "no heartbeat yet: everything");
    }

    @Test
    void aServerAloneKeepsEverything() {
        assertEquals(0, TableClaimer.tablesToHandOff(10, new Cluster(1, 10), 5));
    }

    @Test
    void aNewServerGetsTablesAFewPerRound() {
        // 12 tables, all on the first server; a second one joins: share 6, at most 5 per round.
        assertEquals(5, TableClaimer.tablesToHandOff(12, new Cluster(2, 12), 5));
        assertEquals(1, TableClaimer.tablesToHandOff(7, new Cluster(2, 12), 5));
        assertEquals(0, TableClaimer.tablesToHandOff(6, new Cluster(2, 12), 5));
    }

    @Test
    void smallDifferencesStayPut() {
        // 21 tables on 2 servers: 11 and 10 is as even as it gets.
        assertEquals(0, TableClaimer.tablesToHandOff(11, new Cluster(2, 21), 5));
        // 3 tables on 2 servers: 2 and 1 is fine, 3 and 0 is not.
        assertEquals(0, TableClaimer.tablesToHandOff(2, new Cluster(2, 3), 5));
        assertEquals(1, TableClaimer.tablesToHandOff(3, new Cluster(2, 3), 5));
        // Within 10% of the average: no move even if above the rounded-up share.
        assertEquals(0, TableClaimer.tablesToHandOff(55, new Cluster(2, 100), 5));
        assertEquals(5, TableClaimer.tablesToHandOff(57, new Cluster(2, 100), 5));
    }
}
