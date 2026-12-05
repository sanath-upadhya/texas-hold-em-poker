package com.poker.holdem.admin;

import com.poker.holdem.persistence.entity.ChipTransactionType;
import java.time.Instant;

/**
 * One change to a player's balance.
 *
 * @param amount chips added (positive) or removed (negative)
 * @param tableName the table, for buy-ins and cash-outs
 * @param note the admin's reason, for adjustments
 */
public record AdminChipChangeResponse(long id, ChipTransactionType type, long amount, long balanceAfter,
                                      String tableName, String note, Instant createdAt) {
}
