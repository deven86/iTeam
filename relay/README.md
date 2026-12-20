# iTeam relay

Store-and-forward server for end-to-end encrypted iTeam messages (iPhone/iPad ↔ Android).
One Go program, standard library only — no database server, no Docker, no third-party libraries.

- **Holds:** account list (user id, public key, name, photo, push tokens), encrypted envelopes until
  every device of the recipient has them (then deleted; 30-day limit), encrypted files (45-day limit).
- **Cannot read:** any message, file or preview — all encrypted on the phones.
- **Login:** Sign in with Apple (iOS) / Sign in with Google (Android); "Move my account" link codes.
- **Push:** APNs (.p8 key) and FCM HTTP v1 (service account). Payloads carry only encrypted hints.
- **HTTPS:** built-in Let's Encrypt client, auto-renewal. **Backups:** daily, AES-256-GCM, last 14 kept.
- **Status page:** `/status` (public: ok) and `/status?token=STATUS_TOKEN` (counts, disk, last backup).

## API (JSON, bearer token)
| Call | Purpose |
|---|---|
| `POST /v1/login` | `{provider: apple|google, idToken, linkCode?, device:{id, platform, pushToken, sandbox}}` → token, userID |
| `POST /v1/link` | one-time "Move my account" code (10 min) |
| `PUT /v1/me/profile` · `PUT /v1/me/seen` · `PUT /v1/me/device` | profile, last seen (null = hidden), push token |
| `POST /v1/profiles` | `{ids, seenOnly?}` public keys, names, photos, last seen |
| `POST /v1/send` | up to 300 envelopes `{id, rcpt, conv, kind, loud, body, hint}`; sender is set by the server |
| `GET /v1/inbox?after=&wait=` | new envelopes; `wait` (≤55 s) holds the request for instant delivery |
| `POST /v1/ack` | `{upTo}` this device has stored everything up to seq |
| `PUT/GET /v1/blobs/{id}` | encrypted files, 100 MB max |
| `DELETE /v1/me` | delete account and everything stored for it |

## Limits (20 Dec 2026)
One account — or someone who is not signed in at all — cannot use up the server's disk or memory. Each limit has a
default and can be changed in `/etc/iteam-relay/relay.env` (megabytes):

| Setting | Default | What it does |
|---|---|---|
| `RELAY_MIN_FREE_MB` | 1024 | Files are refused when the disk has less than this free; messages only below a quarter of it |
| `RELAY_BLOB_USER_MB` | 5120 | Files one account may keep on the server at a time (files expire after 45 days) |
| `RELAY_PUB_USER_MB` | 8 | Rooms, room messages and other public records one account may keep |
| `RELAY_PUB_MAX_MB` | 64 | All public records together, without crash reports (held in memory, written into every snapshot) |
| `RELAY_CRASH_MAX_MB` | 32 | All crash reports together. They are never refused for space: the oldest go |
| `RELAY_ANSWER_MAX_MB` | 128 | Long answers (over 64 KB) waiting in memory to be collected, all together. An eighth of it is for people who are not signed in, the rest for signed-in apps |
| `GOMEMLIMIT` | not set | Go's own soft memory limit. On a 1 GB server set `GOMEMLIMIT=700MiB` |
| `RELAY_PPROF` | off | `127.0.0.1:6060` turns on Go's profiler, on the server itself only (see profile.go) |

Fixed limits: a public record 64 KB (crash report 256 KB; the newest 30 kept per account; 96 KB and the newest 200
kept from apps that are not signed in), large sends eight at a time and two per account, sign-in
challenges and link codes a few per address, a device unused for 180 days is forgotten with its sessions.

Answers (hold.go). Every answer except a file download is put together first and sent after the handler has let go
of the lock, in pieces of 64 KB that each have to be taken within 30 seconds. A long answer needs a place: four at
a time per person (per address when not signed in), a quarter of their room at most, and it waits up to 10 seconds
for one before the app is told 503 "busy, try again" (counted as `busy503` in speed.json). A large send may take as
long as it needs while it keeps arriving: 10 seconds for its first bytes, 45 between pieces, 2 KB a second on
average after the first minute. When the journal cannot be flushed to the disk the program ends and the service
starts it again from what the disk holds (`RestartSec=3`). Rooms go with the account of the person who opened them.

How a refusal is answered matters to the apps already in use. They take every 5xx as "the server is busy" and try
again; Android and PC hold the rest of their queue behind it. So an account at **its own** limit is answered with
413 (the app gives that one file up and carries on), and only the server itself being full with 507 (waiting loses
nothing). See `codeAccountFull` and `codeServerFull` in limits.go.

## Load test
`loadtest/` simulates people using the apps (held-open request, fetch, acknowledge, groups, photos, two devices,
dropped connections) and checks that nothing is lost, delivered twice or delivered with another message's body.
It refuses any address but this machine's, and ends with an error code unless the run was clean (`-outages` for a
run in which the server is stopped on purpose). It does not cover the bulk lane, old app versions or signing in
again; those are in the tests.
```
RELAY_DEV=1 RELAY_DEV_NOLIMIT=1 RELAY_DATA=/tmp/r RELAY_ADDR=127.0.0.1:8099 go run .
go run ./loadtest -url http://127.0.0.1:8099 -users 500 -seconds 20
```

## Run
- Test: `go test -race ./...` · Local: `RELAY_DEV=1 RELAY_DATA=/tmp/r go run .` (plain HTTP on :8080).
- Server: `sudo sh deploy/install.sh relay.example.com you@email.com`, then run the **Relay server**
  workflow with deploy=yes (secrets `RELAY_HOST`, `RELAY_SSH_KEY`).

## Not done yet (needs the app side)
- Migrating current CloudKit users to keep their user id; sealed sender; off-server backup copy (S3).
