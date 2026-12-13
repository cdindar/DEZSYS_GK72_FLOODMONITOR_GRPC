package com.example.floodmonitor.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Arrays;

/**
 * Zentrale Fehlerbehandlung: jede Exception wird hier in eine ApiError-Antwort
 * mit passendem Statuscode umgewandelt. Stacktraces werden nie an den Client geschickt.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // 404 - unbekannte Station / keine Messung
    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(NotFoundException ex, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    // 400 - z.B. from nach to, limit ausserhalb 1-1000
    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ApiError> handleInvalid(InvalidRequestException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
    }

    // 400 - Parameter laesst sich nicht umwandeln (falsches Datum, unbekannte Warnstufe, limit=abc ...)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String message = "Ungueltiger Wert '" + ex.getValue() + "' fuer Parameter '" + ex.getName() + "'";
        Class<?> type = ex.getRequiredType();
        if (type != null && type.isEnum()) {
            message += ". Erlaubt: " + Arrays.toString(type.getEnumConstants());
        } else if (type != null && type.getSimpleName().equals("Instant")) {
            message += ". Erwartet ISO-8601, z.B. 2026-05-01T08:00:00Z";
        }
        return build(HttpStatus.BAD_REQUEST, message, request);
    }

    // 406 - Client verlangt ein Format, das wir nicht liefern koennen.
    // Die Antwort wird hier fix als JSON geschickt (das verlangte Format gibt es ja nicht).
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ApiError> handleNotAcceptable(HttpServletRequest request) {
        ApiError body = new ApiError(406, "Not Acceptable",
                "Format '" + request.getHeader("Accept") + "' wird nicht unterstuetzt. Erlaubt: application/json, application/xml",
                request.getRequestURI());
        return ResponseEntity.status(HttpStatus.NOT_ACCEPTABLE).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    // alles andere: Spring-Fehler (404 falscher Pfad, 405, 415 ...) behalten ihren Statuscode,
    // unerwartete Fehler werden zu 500
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleOther(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse springError) {
            HttpStatus status = HttpStatus.valueOf(springError.getStatusCode().value());
            return build(status, ex.getMessage(), request);
        }
        log.error("Unerwarteter Fehler bei {}", request.getRequestURI(), ex); // Stacktrace nur im Server-Log
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Interner Serverfehler", request);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message, HttpServletRequest request) {
        ApiError body = new ApiError(status.value(), status.getReasonPhrase(), message, request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }
}
