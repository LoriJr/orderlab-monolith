package com.viratech.dtos;

import java.util.List;

public record PageResponse<T>(
        List<T> content,
        int numberOfElements,
        long totalElements,
        int totalPages
) {}
