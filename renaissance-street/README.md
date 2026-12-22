# Renaissance Street

A calm, finite home for artists. [SPEC.md](SPEC.md) says what it is; [CLAUDE.md](CLAUDE.md) holds the guardrails.

**Built so far (step 1):** Google sign-in, accounts, and the two entrances. The Street and the
Artist Studio are placeholder pages.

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
   ./mvnw spring-boot:run
   ```

Open <http://localhost:8080>. Health check: <http://localhost:8080/actuator/health>.

### Without Google credentials

`LocalStreet` (test code, never packaged) swaps Google for a stand-in that signs you in as a made-up person:

```sh
export TEST_DB_URL=jdbc:postgresql://localhost:5432/street TEST_DB_USERNAME=street TEST_DB_PASSWORD=street
./mvnw spring-boot:test-run
```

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
| `SERVER_FORWARD_HEADERS_STRATEGY` | Set to `framework` behind an HTTPS proxy that sets `X-Forwarded-*` itself; otherwise Google gets an `http://` redirect URI |

Sessions live in memory, so a restart signs everyone out.

## Where later pieces fit

- **Daily hours:** audience pages live under `/street/**` and artist pages under `/studio/**`, so the
  schedule can close the first without touching the second.
- **Video:** works will belong to an `artists` row and hold only the CDN's video id.
- **Schema:** always a new file in `src/main/resources/db/migration`; never edit one that has run.
