package pe.edu.utp.tickets.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class LoginAttemptServiceTest {

    private static final String EMAIL = "cliente@demo.local";
    private static final String ADDRESS = "203.0.113.10";
    private static final String OTHER_ADDRESS = "198.51.100.7";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-19T15:00:00Z"));
    private final LoginAttemptService attempts = new LoginAttemptService(clock, 5, 8, Duration.ofMinutes(15));

    @Test
    void allowsAttemptsBelowTheAccountLimit() {
        // Given
        fail(EMAIL, ADDRESS, 4);

        // When / Then
        assertThat(attempts.retryAfter(EMAIL, ADDRESS)).isZero();
    }

    @Test
    void blocksAccountAtLimitForRemainingLockTime() {
        // Given
        fail(EMAIL, ADDRESS, 5);

        // When
        clock.advance(Duration.ofMinutes(5));

        // Then
        assertThat(attempts.retryAfter(EMAIL, ADDRESS)).isEqualTo(Duration.ofMinutes(10));
    }

    @Test
    void accountBlockAppliesFromAnyAddress() {
        // Given
        fail(EMAIL, ADDRESS, 5);

        // When / Then
        assertThat(attempts.retryAfter(EMAIL, OTHER_ADDRESS)).isPositive();
        assertThat(attempts.retryAfter("otro@demo.local", ADDRESS)).isZero();
    }

    @Test
    void blockExpiresWhenLockDurationElapses() {
        // Given
        fail(EMAIL, ADDRESS, 5);

        // When
        clock.advance(Duration.ofMinutes(15));

        // Then
        assertThat(attempts.retryAfter(EMAIL, ADDRESS)).isZero();
    }

    @Test
    void failuresOlderThanLockDurationStartANewCount() {
        // Given
        fail(EMAIL, ADDRESS, 4);
        clock.advance(Duration.ofMinutes(16));

        // When
        fail(EMAIL, ADDRESS, 1);

        // Then
        assertThat(attempts.retryAfter(EMAIL, ADDRESS)).isZero();
    }

    @Test
    void successfulLoginResetsAccountCounter() {
        // Given
        fail(EMAIL, ADDRESS, 4);

        // When (second batch from another address so only the account counter is under test)
        attempts.recordSuccess(EMAIL);
        fail(EMAIL, OTHER_ADDRESS, 4);

        // Then
        assertThat(attempts.retryAfter(EMAIL, OTHER_ADDRESS)).isZero();
    }

    @Test
    void addressIsBlockedWhenGuessingAcrossManyAccounts() {
        // Given
        for (int i = 0; i < 8; i++) {
            attempts.recordFailure("usuario" + i + "@demo.local", ADDRESS);
        }

        // When / Then
        assertThat(attempts.retryAfter("nuevo@demo.local", ADDRESS)).isEqualTo(Duration.ofMinutes(15));
        assertThat(attempts.retryAfter("nuevo@demo.local", OTHER_ADDRESS)).isZero();
    }

    @Test
    void successDoesNotResetAddressCounter() {
        // Given
        for (int i = 0; i < 7; i++) {
            attempts.recordFailure("usuario" + i + "@demo.local", ADDRESS);
        }

        // When
        attempts.recordSuccess(EMAIL);
        attempts.recordFailure(EMAIL, ADDRESS);

        // Then
        assertThat(attempts.retryAfter("nuevo@demo.local", ADDRESS)).isPositive();
    }

    @Test
    void invalidConfigurationIsRejected() {
        // When / Then
        assertThatThrownBy(() -> new LoginAttemptService(clock, 0, 20, Duration.ofMinutes(15)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LoginAttemptService(clock, 5, 20, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void fail(String email, String address, int times) {
        for (int i = 0; i < times; i++) {
            attempts.recordFailure(email, address);
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
