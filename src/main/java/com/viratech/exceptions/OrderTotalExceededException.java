package com.viratech.exceptions;

public class OrderTotalExceededException extends RuntimeException {
    public OrderTotalExceededException(String message) {
        super(message);
    }
}
