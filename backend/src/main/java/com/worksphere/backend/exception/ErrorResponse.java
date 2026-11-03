package com.worksphere.backend.exception;

public record ErrorResponse(
        int status,
        String error,
        String message
) {}
