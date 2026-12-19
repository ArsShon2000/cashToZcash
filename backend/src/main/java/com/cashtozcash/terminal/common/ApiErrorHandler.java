package com.cashtozcash.terminal.common;

import com.cashtozcash.terminal.cash.CashDeviceException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiErrorHandler {

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, String>> api(ApiException e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(CashDeviceException.class)
    ResponseEntity<Map<String, String>> device(CashDeviceException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Купюроприёмник: " + e.getMessage()));
    }
}
