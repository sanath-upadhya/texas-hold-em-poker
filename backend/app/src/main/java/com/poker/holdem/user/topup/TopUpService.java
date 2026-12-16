package com.poker.holdem.user.topup;

import io.github.sanathupadhya.auth.InvalidCredentialsException;
import com.poker.holdem.auth.dto.UserResponse;
import com.poker.holdem.persistence.entity.ChipTransactionEntity;
import com.poker.holdem.persistence.entity.ChipTransactionType;
import com.poker.holdem.persistence.entity.UserEntity;
import com.poker.holdem.persistence.repository.ChipTransactionRepository;
import com.poker.holdem.persistence.repository.TableSeatRepository;
import com.poker.holdem.persistence.repository.UserRepository;
import io.github.sanathupadhya.webbasics.ConflictException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Free chips for players who run low: when all their chips (balance plus chips at tables) add up
 * to less than the threshold, they can top back up to {@code topUpTo}, once per cooldown (a day)
 * counted from the last top-up. Chips at tables count so a stack parked at a table can't qualify.
 */
@Service
@EnableConfigurationProperties(TopUpProperties.class)
public class TopUpService {

    private static final Logger log = LoggerFactory.getLogger(TopUpService.class);

    private final UserRepository users;
    private final TableSeatRepository seats;
    private final ChipTransactionRepository transactions;
    private final TopUpProperties props;
    private final Clock clock;

    public TopUpService(UserRepository users, TableSeatRepository seats, ChipTransactionRepository transactions,
                        TopUpProperties props, Clock clock) {
        this.users = users;
        this.seats = seats;
        this.transactions = transactions;
        this.props = props;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TopUpStatusResponse status(UUID userId) {
        return status(live(users.findById(userId)));
    }

    /**
     * Adds the top-up to the balance. 409 (field {@code topUp}) if the user isn't low on chips or
     * the cooldown from the last top-up is still running.
     */
    @Transactional
    public UserResponse claim(UUID userId) {
        // Locked, so two clicks at once can't both get chips.
        UserEntity user = live(users.findAndLockById(userId));
        TopUpStatusResponse status = status(user);
        if (!status.available()) {
            String reason = status.nextTopUpAt() != null ? "cooldown" : "not-low";
            log.info("Top-up refused: user={} reason={} totalChips={}", user.getUsername(), reason,
                    status.totalChips());
            throw new ConflictException("topUp", status.nextTopUpAt() != null
                    ? "You've already topped up today. Try again after the timer runs out."
                    : "Top-ups are for players with fewer than " + props.threshold() + " chips.");
        }
        user.topUp(status.amount(), clock.instant());
        users.saveAndFlush(user);
        transactions.save(new ChipTransactionEntity(user, ChipTransactionType.TOP_UP, status.amount(),
                user.getChipBalance(), null));
        log.info("Chips topped up: user={} amount={} balance={}", user.getUsername(), status.amount(),
                user.getChipBalance());
        return UserResponse.from(user);
    }

    private TopUpStatusResponse status(UserEntity user) {
        long total = user.getChipBalance() + seats.sumStackByUserId(user.getId());
        Instant now = clock.instant();
        Instant next = user.getLastTopUpAt() == null ? null : user.getLastTopUpAt().plus(props.cooldown());
        if (next != null && !next.isAfter(now)) {
            next = null;
        }
        boolean available = next == null && total < props.threshold();
        return new TopUpStatusResponse(available, available ? props.topUpTo() - total : 0, total,
                props.threshold(), props.topUpTo(), next);
    }

    private static UserEntity live(Optional<UserEntity> user) {
        return user.filter(u -> u.getDeletedAt() == null).orElseThrow(InvalidCredentialsException::new);
    }
}
