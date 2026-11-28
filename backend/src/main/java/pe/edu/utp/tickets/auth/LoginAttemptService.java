package pe.edu.utp.tickets.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Throttles failed logins (OWASP A07) per account and per client address.
 *
 * <p>An account or address is blocked once it reaches its failure limit, and the
 * block lasts {@code lock-duration} counted from the last failure. Unknown emails
 * are tracked exactly like existing ones, so the response never reveals whether
 * an account exists. A successful login clears the account counter but never the
 * address counter, so one valid account cannot be used to keep guessing others.
 */
@Component
public class LoginAttemptService {

    private static final long MAX_TRACKED_KEYS = 100_000;

    private final Clock clock;
    private final int maxPerAccount;
    private final int maxPerAddress;
    private final Duration lockDuration;
    private final Cache<String, Failures> failures;

    @Autowired
    public LoginAttemptService(
            @Value("${app.login.max-failures-per-account:5}") int maxPerAccount,
            @Value("${app.login.max-failures-per-address:20}") int maxPerAddress,
            @Value("${app.login.lock-duration:15m}") Duration lockDuration
    ) {
        this(Clock.systemUTC(), maxPerAccount, maxPerAddress, lockDuration);
    }

    LoginAttemptService(Clock clock, int maxPerAccount, int maxPerAddress, Duration lockDuration) {
        if (maxPerAccount < 1 || maxPerAddress < 1) {
            throw new IllegalArgumentException("Los límites de intentos de inicio de sesión deben ser positivos");
        }
        if (lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("La duración del bloqueo debe ser positiva");
        }
        this.clock = clock;
        this.maxPerAccount = maxPerAccount;
        this.maxPerAddress = maxPerAddress;
        this.lockDuration = lockDuration;
        // The size bound keeps memory flat when an attacker sprays random emails.
        this.failures = CacheBuilder.newBuilder()
                .maximumSize(MAX_TRACKED_KEYS)
                .expireAfterWrite(lockDuration)
                .build();
    }

    private record Failures(int count, Instant last) {}

    /** Returns how long the caller must wait, or {@link Duration#ZERO} when a login attempt is allowed. */
    public Duration retryAfter(String account, String address) {
        Instant now = clock.instant();
        Duration byAccount = remaining(accountKey(account), maxPerAccount, now);
        Duration byAddress = remaining(addressKey(address), maxPerAddress, now);
        return byAccount.compareTo(byAddress) >= 0 ? byAccount : byAddress;
    }

    public void recordFailure(String account, String address) {
        Instant now = clock.instant();
        increment(accountKey(account), now);
        increment(addressKey(address), now);
    }

    public void recordSuccess(String account) {
        failures.invalidate(accountKey(account));
    }

    private Duration remaining(String key, int max, Instant now) {
        Failures current = failures.getIfPresent(key);
        if (current == null || current.count() < max) {
            return Duration.ZERO;
        }
        Duration left = Duration.between(now, current.last().plus(lockDuration));
        return left.isNegative() ? Duration.ZERO : left;
    }

    private void increment(String key, Instant now) {
        failures.asMap().compute(key, (k, current) -> {
            if (current == null || !now.isBefore(current.last().plus(lockDuration))) {
                return new Failures(1, now);
            }
            return new Failures(current.count() + 1, now);
        });
    }

    private static String accountKey(String account) {
        return "account:" + account;
    }

    private static String addressKey(String address) {
        return "address:" + address;
    }
}
