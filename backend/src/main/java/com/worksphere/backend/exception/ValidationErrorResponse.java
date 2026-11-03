package com.worksphere.backend.exception;

import java.util.List;

public record ValidationErrorResponse(
        int status,
        String error,
        List<String> messages
) {}