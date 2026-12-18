package com.iacuitydemo.web.dto;

/** Uniform error body: {@code { "error": "CODE", "message": "..." } }. */
public record ErrorResponse(String error, String message) {
}
