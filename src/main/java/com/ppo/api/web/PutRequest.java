package com.ppo.api.web;

/**
 * Request body for {@code PUT /api/cache/{key}}.
 *
 * @param value non-null value to store
 * @param ttlSeconds optional positive time-to-live in seconds; {@code null} means never expires
 */
public record PutRequest(String value, Long ttlSeconds) {}
