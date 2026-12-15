package com.poker.holdem.metrics;

import com.poker.holdem.table.TableService;
import com.poker.holdem.table.api.TableSocketHandler;
import com.poker.holdem.table.practice.PracticeTables;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * How many of something there are right now, read when the metrics are scraped (every 30 s).
 * Per server: tables and practice tables running here, table WebSockets open here. For the
 * whole site (the same on every server, so take the max, not the sum): players seated at open
 * tables.
 */
@Component
public class AppGauges implements MeterBinder {

    private static final String SEATED = """
            SELECT count(DISTINCT s.user_id)
            FROM table_seats s JOIN poker_tables t ON t.id = s.table_id
            WHERE t.status = 'OPEN'
            """;

    // Providers: the services are looked up when the metrics are read, not when the registry is made.
    private final ObjectProvider<TableService> tables;
    private final ObjectProvider<PracticeTables> practice;
    private final ObjectProvider<TableSocketHandler> sockets;
    private final ObjectProvider<JdbcClient> jdbc;

    public AppGauges(ObjectProvider<TableService> tables, ObjectProvider<PracticeTables> practice,
                     ObjectProvider<TableSocketHandler> sockets, ObjectProvider<JdbcClient> jdbc) {
        this.tables = tables;
        this.practice = practice;
        this.sockets = sockets;
        this.jdbc = jdbc;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        AppMetrics.preregister(registry);
        Gauge.builder("holdem.tables.running", this,
                        g -> g.tables.stream().mapToInt(t -> t.runningTables().size()).sum())
                .description("Public and private tables running on this server")
                .register(registry);
        Gauge.builder("holdem.practice.tables.running", this,
                        g -> g.practice.stream().mapToInt(PracticeTables::runningCount).sum())
                .description("Practice tables running on this server")
                .register(registry);
        Gauge.builder("holdem.sockets.open", this,
                        g -> g.sockets.stream().mapToInt(TableSocketHandler::openSockets).sum())
                .description("Table WebSockets open on this server")
                .register(registry);
        Gauge.builder("holdem.players.seated", this, AppGauges::seatedPlayers)
                .description("Players with a seat at an open table, on the whole site")
                .register(registry);
    }

    private double seatedPlayers() {
        JdbcClient client = jdbc.getIfAvailable();
        if (client == null) {
            return Double.NaN;
        }
        try {
            return client.sql(SEATED).query(Long.class).single();
        } catch (RuntimeException e) {
            // The database is down: the gauge shows no value rather than failing the scrape.
            return Double.NaN;
        }
    }
}
