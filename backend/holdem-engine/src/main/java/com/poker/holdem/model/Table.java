package com.poker.holdem.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** A poker table with a fixed number of seats and a dealer button. */
public class Table {

    public static final int MIN_SEATS = 2;
    public static final int MAX_SEATS = 10;

    private final Player[] seats;
    private int dealerButtonIndex = -1;

    public Table(int maxSeats) {
        if (maxSeats < MIN_SEATS || maxSeats > MAX_SEATS) {
            throw new IllegalArgumentException(
                    "maxSeats must be between " + MIN_SEATS + " and " + MAX_SEATS);
        }
        this.seats = new Player[maxSeats];
    }

    /** Seats the player in a specific seat. */
    public void seatPlayer(Player player, int seatIndex) {
        Objects.requireNonNull(player, "player");
        if (seatIndex < 0 || seatIndex >= seats.length) {
            throw new IllegalArgumentException("No seat " + seatIndex);
        }
        if (seats[seatIndex] != null) {
            throw new IllegalStateException("Seat " + seatIndex + " is taken");
        }
        if (findSeat(player.getId()).isPresent()) {
            throw new IllegalStateException("Player " + player.getId() + " is already seated");
        }
        seats[seatIndex] = player;
    }

    /** Seats the player in the first empty seat and returns its index. */
    public int seatPlayer(Player player) {
        for (int i = 0; i < seats.length; i++) {
            if (seats[i] == null) {
                seatPlayer(player, i);
                return i;
            }
        }
        throw new IllegalStateException("Table is full");
    }

    /** Removes the player with the given id. Returns false if they were not seated. */
    public boolean removePlayer(String playerId) {
        Optional<Seat> seat = findSeat(playerId);
        seat.ifPresent(s -> seats[s.index()] = null);
        return seat.isPresent();
    }

    /**
     * Moves the dealer button clockwise to the next occupied seat. On the first call it goes to
     * the first occupied seat.
     */
    public void moveButton() {
        if (occupiedCount() == 0) {
            throw new IllegalStateException("No players seated");
        }
        int i = dealerButtonIndex;
        do {
            i = (i + 1) % seats.length;
        } while (seats[i] == null);
        dealerButtonIndex = i;
    }

    public Optional<Seat> findSeat(String playerId) {
        for (int i = 0; i < seats.length; i++) {
            if (seats[i] != null && seats[i].getId().equals(playerId)) {
                return Optional.of(new Seat(i, seats[i]));
            }
        }
        return Optional.empty();
    }

    /** Occupied seats in seat order. */
    public List<Seat> getOccupiedSeats() {
        List<Seat> result = new ArrayList<>();
        for (int i = 0; i < seats.length; i++) {
            if (seats[i] != null) {
                result.add(new Seat(i, seats[i]));
            }
        }
        return result;
    }

    public int occupiedCount() {
        int count = 0;
        for (Player p : seats) {
            if (p != null) {
                count++;
            }
        }
        return count;
    }

    public int getMaxSeats() {
        return seats.length;
    }

    /** Seat index of the dealer button, or -1 if it has not been placed yet. */
    public int getDealerButtonIndex() {
        return dealerButtonIndex;
    }
}
