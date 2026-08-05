# LRU Cache

A thread-safe, bounded **LRU cache** for Java 21 with **O(1)** `get`/`put`/`remove` and
**per-entry TTL** with lazy eviction. Concurrency is achieved through fine-grained
**lock-striping** (independent per-shard locks, no single global lock), which scales to millions
of operations per second under 16-thread contention.

> **A note on "lock-free".** This cache is **not** lock-free in the academic sense. A strictly
> ordered, genuinely lock-free LRU is a research-grade problem; the honest, well-understood way to
> get high concurrency *and* exact O(1) LRU is **lock-striping**: shard the key space and give each
> shard its own short-lived lock so unrelated keys never contend. That is what this implementation
> does, and the README describes it as such rather than overclaiming.

## Highlights

- **O(1)** `get` / `put` / `remove` — a `HashMap` for lookup plus an intrusive doubly-linked list
  for recency ordering.
- **Exact LRU** eviction within a shard; **exact global LRU** when constructed with
  `concurrencyLevel == 1`.
- **Per-entry TTL** (`put(key, value, Duration)`) with **lazy eviction** — expired entries are
  purged on the next access, with no background threads.
- **Thread-safe** via lock-striping; verified by a deterministic 16-thread stress suite.
- **Zero dependencies** beyond the JDK (JUnit 5 for tests only).

## Design

```
LruCache<K,V>                       // public, thread-safe
  ├── segment selection: spread(key.hashCode()) & mask
  └── Segment<K,V>[]  (S = power-of-two shards, capacity split evenly)
        ├── ReentrantLock            // one short-lived lock per shard
        ├── HashMap<K, Node>         // O(1) lookup
        └── intrusive doubly-linked list
              head <-> ... <-> tail  // MRU ............ LRU
```

- **Why lock-striping.** A single global lock around an LRU list serialises every operation. By
  sharding keys across `S` independent segments, threads touching different keys take different
  locks and proceed in parallel. The total capacity is partitioned across shards, so the global
  size can never exceed the configured capacity.
- **Hot path holds no I/O under the lock.** Each operation is a `HashMap` lookup and a constant
  number of pointer splices; the lock is held for a few instructions only.
- **No lock-ordering hazard.** A thread holds at most one segment lock at any time, so the design
  is deadlock-free by construction.

| Operation        | Complexity        | Notes                                            |
|------------------|-------------------|--------------------------------------------------|
| `get`            | O(1) amortised    | lookup + splice to MRU; lazily drops if expired  |
| `put`            | O(1) amortised    | insert/replace + evict LRU if over capacity      |
| `remove`         | O(1) amortised    | lookup + unlink                                  |
| `size` / `clear` | O(S)              | folds over the `S` shards                         |

### TTL semantics

- TTL is **absolute from the moment of `put`** — a `get` does **not** renew it.
- Expiry is **lazy**: an expired entry stays in the map (and is counted by `size()`) until it is
  next accessed, at which point `get` returns empty and removes it. There are no timer threads.
- `put(key, value)` stores an entry that **never** expires.

## Usage

```java
import com.ppo.cache.Cache;
import com.ppo.cache.LruCache;
import java.time.Duration;
import java.util.Optional;

Cache<String, byte[]> cache = new LruCache<>(10_000);        // capacity 10k, default 16-way striping

cache.put("session:42", payload);                            // never expires
cache.put("token:abc", token, Duration.ofMinutes(5));        // per-entry TTL

Optional<byte[]> hit = cache.get("session:42");              // refreshes recency
cache.remove("token:abc");
int live = cache.size();

// Need strict global LRU ordering? Use a single segment:
Cache<String, String> strict = new LruCache<>(1_000, 1);
```

Contract: keys and values are non-null (`NullPointerException` otherwise); `capacity` and
`concurrencyLevel` must be positive; a TTL must be strictly positive.

## Build & run

Requires **JDK 21** and Maven. The `Makefile` pins the build to JDK 21 because
`google-java-format` (used by Spotless) cannot parse with newer JDK compiler internals.

```bash
make test     # run the JUnit 5 suite
make cover    # tests + JaCoCo report -> target/site/jacoco/index.html
make lint     # spotless:check (google-java-format)
make fmt      # spotless:apply
make run      # run the throughput benchmark
```

## Tests

43 tests across four suites, all deterministic (no real sleeps — TTL uses an injectable `Ticker`,
concurrency uses a `CyclicBarrier`):

- **`SegmentTest`** — eviction, recency promotion, lazy TTL purge on a single shard.
- **`LruCacheTest`** — public API, exact LRU ordering, capacity bound, argument validation
  (parameterised).
- **`TtlCacheTest`** — visibility before expiry, expiry at the boundary, no-TTL longevity, expiry
  re-arming, lazy purge.
- **`LruCacheConcurrencyTest`** — 16 threads released together hammer a shared cache; any
  race-induced corruption surfaces as an exception and fails the build, and the capacity invariant
  is asserted afterward.

## Benchmark

`make run` launches a 16-thread harness (warmup + 5 s timed phase, 80/20 read/write, capacity
100k over a 1M key space so eviction runs continuously).

Measured on an **Apple M3 Pro (11 cores), JDK 21, macOS 15.7** — three consecutive runs:

| Run | Throughput        |
|-----|-------------------|
| 1   | 7.80M ops/sec     |
| 2   | 7.61M ops/sec     |
| 3   | 8.14M ops/sec     |

≈ **7.6–8.1M ops/sec**, comfortably above the 3M target. Tune via
`mvn exec:java -Dexec.args="<threads> <capacity> <keyspace> <readPercent>"`.

> This is a hand-rolled harness, **not JMH**: it does not isolate GC pauses or per-thread variance,
> and each operation includes a cheap `Random` call. Read the figure as an order-of-magnitude
> indicator that varies with hardware and JVM.

## REST microservice (write-through to PostgreSQL)

The cache is also exposed as a **Spring Boot** microservice (`com.ppo.api`) backed by **PostgreSQL**
as a **write-through / read-through** store, so cached values are durable and survive restarts.

- **Write-through** — `put` persists to PostgreSQL *first*, then updates the in-memory `LruCache`; a
  value is never acknowledged before it is durable.
- **Read-through** — a cache hit is served from memory; on a miss the service loads from PostgreSQL,
  repopulates the cache (honouring any remaining TTL), and returns the value.
- **Per-entry TTL** is carried through to the store (`expires_at`) and re-armed on read-through.

### Endpoints

| Method   | Path                | Body / result                                                        |
|----------|---------------------|----------------------------------------------------------------------|
| `GET`    | `/api/cache/{key}`  | `200 {"key","value"}` on hit, `404` if absent/expired                |
| `PUT`    | `/api/cache/{key}`  | `{"value":"...","ttlSeconds":300}` (ttl optional) → `204`            |
| `DELETE` | `/api/cache/{key}`  | `204` if removed, `404` if it existed nowhere                        |
| `GET`    | `/api/stats`        | `200` size, capacity, hits, misses, hitRatio, puts, store read/write |

### Run it

```bash
docker compose up -d          # local PostgreSQL (db/user/pass = lru)
mvn spring-boot:run           # service on :8080

curl -X PUT localhost:8080/api/cache/session:42 \
  -H 'Content-Type: application/json' -d '{"value":"payload","ttlSeconds":300}'
curl localhost:8080/api/cache/session:42
curl localhost:8080/api/stats
```

Datasource is configurable via `JDBC_URL` / `JDBC_USER` / `JDBC_PASSWORD` (see
`src/main/resources/application.yml`).

### Integration tests

`CacheApiIntegrationTest` drives the full HTTP stack with `MockMvc` against an in-memory **H2**
database (PostgreSQL compatibility mode), so it runs with no external services and stays
deterministic. It covers write-through persistence, read-through load on a cache miss, `404`
handling, delete, TTL persistence, and the stats counters.

## Limitations / honest notes

- **Approximate-but-bounded global LRU under sharding.** With more than one segment, eviction is
  exact *within* a shard but not across shards (a globally-cold key in a busy shard can outlive a
  warmer key in a quiet one). Use `concurrencyLevel == 1` for exact global LRU at the cost of
  parallelism.
- **Lazy TTL only.** Expired entries occupy capacity until accessed; there is no proactive sweeper.
- Not lock-free (see the note at the top).

## Layout

```
src/main/java/com/ppo/cache/   Cache, Ticker, LruCache, Segment, Node
src/main/java/com/ppo/bench/   LruBenchmark (throughput harness)
src/main/java/com/ppo/api/     Spring Boot service: controller, service, JPA store, config
src/test/java/com/ppo/cache/   Segment / LruCache / Ttl / Concurrency tests, FakeTicker
src/test/java/com/ppo/api/     CacheApiIntegrationTest (MockMvc + H2)
```
