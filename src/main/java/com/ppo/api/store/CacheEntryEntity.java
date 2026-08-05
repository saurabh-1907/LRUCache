package com.ppo.api.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Durable representation of a cached value in the PostgreSQL write-through store.
 *
 * <p>The store is the system of record: {@code put} persists here first and then populates the
 * in-memory cache, and a cache miss falls back to a lookup here (read-through).
 */
@Entity
@Table(name = "cache_entries")
public class CacheEntryEntity {

  @Id
  @Column(name = "cache_key", nullable = false, length = 512)
  private String cacheKey;

  @Column(name = "cache_value", nullable = false, columnDefinition = "text")
  private String value;

  /** Absolute expiry instant, or {@code null} for an entry that never expires. */
  @Column(name = "expires_at")
  private Instant expiresAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected CacheEntryEntity() {
    // for JPA
  }

  public CacheEntryEntity(String cacheKey, String value, Instant expiresAt, Instant updatedAt) {
    this.cacheKey = cacheKey;
    this.value = value;
    this.expiresAt = expiresAt;
    this.updatedAt = updatedAt;
  }

  public String getCacheKey() {
    return cacheKey;
  }

  public String getValue() {
    return value;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
