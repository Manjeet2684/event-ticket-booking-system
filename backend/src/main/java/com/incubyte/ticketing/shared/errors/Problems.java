package com.incubyte.ticketing.shared.errors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.util.TreeMap;

@RestControllerAdvice
public class Problems {
    public static ProblemDetail of(HttpStatus status, String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }

    @ExceptionHandler(RuleViolation.class)
    ProblemDetail violation(RuleViolation violation) {
        return of(HttpStatus.valueOf(violation.status), violation.code, violation.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidFields(MethodArgumentNotValidException exception) {
        var fields = new TreeMap<String, String>();
        exception.getFieldErrors().forEach(error -> fields.putIfAbsent(error.getField(),
                error.isBindingFailure() ? "Invalid value" : error.getDefaultMessage()));
        var problem = of(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Check the indicated fields.");
        problem.setProperty("errors", fields);
        return problem;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail unreadableBody() {
        return of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request is invalid.");
    }
}
