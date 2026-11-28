package pe.edu.utp.tickets.api;

import java.time.Duration;

import org.springframework.http.HttpStatus;

public class TooManyAttemptsException extends ApiException {

    private final long retryAfterSeconds;

    public TooManyAttemptsException(Duration retryAfter) {
        super(HttpStatus.TOO_MANY_REQUESTS, message(retryAfter));
        this.retryAfterSeconds = Math.max(1, ceilDiv(retryAfter.toMillis(), 1000));
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    private static String message(Duration retryAfter) {
        long minutes = Math.max(1, ceilDiv(retryAfter.toMillis(), 60_000));
        return "Demasiados intentos fallidos. Intenta nuevamente en "
                + minutes + (minutes == 1 ? " minuto." : " minutos.");
    }

    private static long ceilDiv(long value, long divisor) {
        return -Math.floorDiv(-value, divisor);
    }
}
