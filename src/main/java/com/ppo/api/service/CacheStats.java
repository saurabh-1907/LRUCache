package com.ppo.api.service;

/**
 * Snapshot of cache activity returned by the {@code /api/stats} endpoint.
 *
 * @param size live entries currently held in memory
 * @param capacity configured maximum number of entries
 * @param hits lookups served from the in-memory cache
 * @param misses lookups that fell through to the durable store
 * @param hitRatio hits / (hits + misses), or 0 when there have been no lookups
 * @param puts writes accepted by the service
 * @param storeReads read-through lookups issued against the store
 * @param storeWrites write-through saves issued against the store
 */
public record CacheStats(
    int size,
    int capacity,
    long hits,
    long misses,
    double hitRatio,
    long puts,
    long storeReads,
    long storeWrites) {}
