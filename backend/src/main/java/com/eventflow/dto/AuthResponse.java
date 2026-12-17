package com.eventflow.dto;

public record AuthResponse(String token, UserResponse user) {
}
