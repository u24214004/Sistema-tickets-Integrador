package pe.edu.utp.tickets.api;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

    @ExceptionHandler(TooManyAttemptsException.class)
    public ResponseEntity<?> handleTooManyAttempts(TooManyAttemptsException e) {
        return ResponseEntity
                .status(e.getStatus())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()))
                .body(Map.of("message", e.getMessage()));
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<?> handleBusinessException(ApiException e) {
        return ResponseEntity
                .status(e.getStatus())
                .body(Map.of("message", e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleValidationException(MethodArgumentNotValidException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(error ->
                fields.putIfAbsent(error.getField(), error.getDefaultMessage())
        );

        return ResponseEntity
                .badRequest()
                .body(Map.of(
                        "message", "Revisa los datos ingresados",
                        "fields", fields
                ));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<?> handleInvalidRequest(Exception e) {
        return ResponseEntity
                .badRequest()
                .body(Map.of("message", "Solicitud inválida"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleUnexpectedException(Exception e) {
        // Spring MVC client errors (unknown route, unsupported method or media type) keep their 4xx status.
        if (e instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
            return ResponseEntity
                    .status(response.getStatusCode())
                    .headers(response.getHeaders())
                    .body(Map.of("message", clientErrorMessage(response.getStatusCode().value())));
        }

        // Do not log request payloads, exception messages or SQL values.
        log.error("Error inesperado de tipo {}", e.getClass().getSimpleName());
        return ResponseEntity
                .internalServerError()
                .body(Map.of("message", "No se pudo completar la operación"));
    }

    private static String clientErrorMessage(int status) {
        return switch (status) {
            case 404 -> "Recurso no encontrado";
            case 405 -> "Método no permitido";
            default -> "Solicitud inválida";
        };
    }
}
