package com.ppo.api.store;

import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data repository for the PostgreSQL write-through store. */
public interface CacheEntryRepository extends JpaRepository<CacheEntryEntity, String> {}
