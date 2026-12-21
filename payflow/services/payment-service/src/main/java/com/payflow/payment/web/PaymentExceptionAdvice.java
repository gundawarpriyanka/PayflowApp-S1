package com.payflow.payment.web;

import com.payflow.common.web.GlobalExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** Maps persistence races to 409 instead of 500 (runs before the shared GlobalExceptionHandler). */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PaymentExceptionAdvice {

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> optimisticLock(ObjectOptimisticLockingFailureException ex, HttpServletRequest req) {
        return GlobalExceptionHandler.problem(HttpStatus.CONFLICT, "conflict",
                "The payment was modified concurrently; please retry", req);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> integrity(DataIntegrityViolationException ex, HttpServletRequest req) {
        return GlobalExceptionHandler.problem(HttpStatus.CONFLICT, "conflict",
                "The request conflicts with the current state of the resource", req);
    }
}
