package com.viratech.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> resourceNotFoundExceptionHandler(ResourceNotFoundException ex){
        int status = HttpStatus.NOT_FOUND.value();
        String message = ex.getMessage();
        LocalDateTime timestamp = LocalDateTime.now();

        return ResponseEntity.status(status).body(new ErrorResponse(
                status,
                message,
                timestamp
        ));
    }
}
