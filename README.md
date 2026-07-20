# learn-mini-redis

A tiny Redis-like TCP server in Kotlin with coroutines: SET/GET/DEL with
per-key expiry, a subset of the RESP protocol, and many concurrent clients.

This is a TEACHING project. The primary deliverable is the git history:
each pull request is a chapter, each commit a mini-lesson. Read it commit
by commit like a guided tutorial. Substantive commit bodies explain what
changed, why this approach, and which alternative was rejected.

## What this teaches

The mental model: a server is a loop that turns bytes into meaning and
back. One coroutine accepts connections, one coroutine per client turns
RESP frames into commands, one confined dispatcher owns all state. Every
other decision in the repo is a consequence of keeping those three layers
(transport, protocol, semantics) from leaking into each other.

- How a TCP server accepts and serves many clients with coroutines
- How a length-prefixed wire protocol (RESP) is decoded from a byte
  stream, including partial reads and framing
- How to make an in-memory store safe under concurrency, and how to
  choose between Mutex, actor, and dispatcher confinement
- Lazy expiry: trading memory for simplicity, the way real Redis starts

## Suggested reading order

Each PR is based on the previous one, so every diff is incremental.
Within a PR, read tests before implementation; the commit bodies carry
the lessons.

1. [PR 1: TCP accept loop and echo](../../pull/1)
2. [PR 2: RESP decode and encode](../../pull/2)
3. [PR 3: Command dispatch PING/SET/GET/DEL](../../pull/3)
4. [PR 4: Concurrency-safe store, the mechanism choice is the lesson](../../pull/4)
5. [PR 5: EXPIRE/TTL with lazy eviction](../../pull/5)
6. [PR 6: Integration tests over a real socket](../../pull/6)
7. [PR 7: Self-review and known limitations](../../pull/7)

## Trade-offs

| Decision | Chosen | Alternative | Why |
| --- | --- | --- | --- |
| IO model | Blocking sockets on Dispatchers.IO | NIO selectors, Ktor sockets | Top-to-bottom control flow, zero dependencies; caps out near the IO pool size |
| Store safety | Confinement to limitedParallelism(1) | Mutex-guarded map, actor + Channel | Structural safety (no method can forget to lock), mirrors Redis's single-threaded data plane |
| Expiry | Lazy eviction on access | Background sweeper coroutine | One writer to reason about; costs memory for unread expired keys |
| Value model | UTF-8 String | ByteArray | Simpler everywhere; loses binary safety real Redis has |
| Protocol errors | Reply -ERR, then close | Keep reading | After a framing violation the next request boundary is unknowable |
| Decoder style | Blocking, stream-is-the-buffer | Incremental parser with resumable state | RESP's length prefixes make blocking reads sufficient; real Redis needs the parser because it is non-blocking |
| Test stack | JUnit 5 runner + Kotest assertion DSL | Kotest framework | Universal runner support with prose-like assertions |

## Running

```sh
./gradlew test        # run all tests
./gradlew run         # serve on 6379
./gradlew run --args="7000"   # serve on a custom port
```

Talk to it with any RESP client, e.g. `redis-cli -p 6379`, then
`SET greeting hello`, `GET greeting`, `EXPIRE greeting 5`, `TTL greeting`.

## References

- Official docs first:
  - RESP protocol spec: https://redis.io/docs/latest/develop/reference/protocol-spec/
  - Redis EXPIRE semantics: https://redis.io/docs/latest/commands/expire/
  - Kotlin coroutines: https://kotlinlang.org/docs/coroutines-overview.html
  - Shared mutable state and concurrency: https://kotlinlang.org/docs/shared-mutable-state-and-concurrency.html
- https://github.com/codecrafters-io/build-your-own-x
