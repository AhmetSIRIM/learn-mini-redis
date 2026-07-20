# learn-mini-redis

A tiny Redis-like TCP server in Kotlin with coroutines: SET/GET/DEL with
per-key expiry, a subset of the RESP protocol, and many concurrent clients.

This is a TEACHING project. The primary deliverable is the git history:
each pull request is a chapter, each commit a mini-lesson. Read it commit
by commit like a guided tutorial.

## What this teaches

- How a TCP server accepts and serves many clients with coroutines
- How a length-prefixed wire protocol (RESP) is decoded from a byte stream,
  including partial reads and framing
- How to make an in-memory store safe under concurrency, and how to choose
  between Mutex, actor, and dispatcher confinement
- Lazy expiry: trading memory for simplicity, the way real Redis starts

## Suggested reading order

Read the PRs in order; each is based on the previous one, so every diff is
incremental.

1. TCP accept loop and echo
2. RESP decode and encode
3. Command dispatch: PING/SET/GET/DEL
4. Concurrency-safe store (the mechanism choice is the lesson)
5. Expiry: EXPIRE/TTL with lazy eviction
6. Integration tests over a real socket
7. Self-review and known limitations

## Trade-offs

To be filled as milestones land: decision | chosen | alternative | why.

## Running

```sh
./gradlew test        # run all tests
./gradlew run         # start the server (wired up in later milestones)
```

## References

- Official docs first:
  - RESP protocol spec: https://redis.io/docs/latest/develop/reference/protocol-spec/
  - Kotlin coroutines: https://kotlinlang.org/docs/coroutines-overview.html
- https://github.com/codecrafters-io/build-your-own-x
