# Renaissance Street

A calm, finite home for artists. [SPEC.md](SPEC.md) says what it is; [CLAUDE.md](CLAUDE.md) holds the guardrails.

**Built so far (steps 1 to 3):** Google sign-in, accounts and the two entrances; in the Artist Studio,
a gallery, video uploads saved as drafts, and submitting for review; for admins, a review queue
and an audit log. The Street is a placeholder page.

Java 21 · Spring Boot 4 · Maven (wrapper included) · PostgreSQL 16 · Flyway · Thymeleaf

## Run it

1. Start a local PostgreSQL:

   ```sh
   docker run -d --name street-db -p 5432:5432 \
     -e POSTGRES_DB=street -e POSTGRES_USER=street -e POSTGRES_PASSWORD=street postgres:16-alpine
   ```

2. In [Google Cloud Console → Credentials](https://console.cloud.google.com/apis/credentials), create an
   **OAuth client ID** of type *Web application* with this authorised redirect URI:
   `http://localhost:8080/login/oauth2/code/google`

3. Set the environment and start. Flyway creates the tables on startup.

   ```sh
   export DB_URL=jdbc:postgresql://localhost:5432/street DB_USERNAME=street DB_PASSWORD=street
   export GOOGLE_CLIENT_ID=... GOOGLE_CLIENT_SECRET=...
   export SESSION_COOKIE_SECURE=false   # local http only; leave unset in production
   export VIDEO_STORAGE=stub            # throws uploads away; leave unset to use Bunny
   ./mvnw spring-boot:run
   ```

Open <http://localhost:8080>. Health check: <http://localhost:8080/actuator/health>.

### Without Google credentials

`LocalStreet` (test code, never packaged) swaps Google for a stand-in that signs you in as a made-up person:

```sh
export TEST_DB_URL=jdbc:postgresql://localhost:5432/street TEST_DB_USERNAME=street TEST_DB_PASSWORD=street
./mvnw spring-boot:test-run
```

## Bunny.net Stream

1. In the [Bunny dashboard](https://dash.bunny.net), open **Stream** and create a video library.
2. On the library's **API** page, copy the **Video Library ID** and the **API key**. Use this library's
   own key, not the account-wide one.
3. In the library's **Security** settings, turn on **embed view token authentication** and block direct
   file access, then copy the **token authentication key**. Without this, anyone who learns a video's id
   could watch it before it has been reviewed. The app signs a two-hour player link for each reviewer.

4. Set all three, and leave `VIDEO_STORAGE` unset:

   ```sh
   export BUNNY_STREAM_LIBRARY_ID=123456 BUNNY_STREAM_API_KEY=... BUNNY_STREAM_TOKEN_KEY=...
   ```

The keys are only ever used by the server. Without these variables the app refuses to start.

## Admins

Admins are appointed in the database, never through the app. The person signs in once first, then:

```sql
SELECT id, email, display_name FROM users;
UPDATE users SET is_admin = true WHERE id = ...;
```

They then get a "Review submitted works" link on the home page. Each decision is saved together with
its entry in `admin_audit`, which the database refuses to change or delete from.

Approvals record the content policy in force. That is a placeholder, `draft-1`, until the real policy is
signed off; add the real one with a migration that inserts into `policy_versions`.

## Test it

```sh
./mvnw test
```

Tests run against a real PostgreSQL. With Docker running, Testcontainers starts one. Otherwise set
`TEST_DB_URL`, `TEST_DB_USERNAME` and `TEST_DB_PASSWORD` to a **disposable** database: the tests empty its tables.

## Production settings

| Variable | |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Required |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Required |
| `BUNNY_STREAM_LIBRARY_ID`, `BUNNY_STREAM_API_KEY`, `BUNNY_STREAM_TOKEN_KEY` | Required |
| `VIDEO_MAX_SIZE` | Largest upload, default `2GB`. Bunny advises resumable uploads, which we don't have yet, above that. The server needs this much free temporary disk per simultaneous upload, and any proxy in front must allow it too |
| `SERVER_FORWARD_HEADERS_STRATEGY` | Set to `framework` behind an HTTPS proxy that sets `X-Forwarded-*` itself; otherwise Google gets an `http://` redirect URI |

Sessions live in memory, so a restart signs everyone out.

## Where later pieces fit

- **Daily hours:** audience pages live under `/street/**` and artist pages under `/studio/**`, so the
  schedule can close the first without touching the second.
- **Video:** everything goes through `VideoStorage`; a work holds only the CDN's video id.
- **Schema:** always a new file in `src/main/resources/db/migration`; never edit one that has run.
