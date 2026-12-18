# LiteTalk — Android + backend starter

LiteTalk is a self-hostable messaging application starter. It uses server-issued IDs (`LT-000001`), PostgreSQL, REST authentication, and Socket.IO delivery.

## Important security status

This repository is an **alpha foundation**, not a production-ready secure messenger.
The backend is designed as an opaque message relay: it stores message envelopes as ciphertext and has no API for plaintext. However, the Android client currently contains a crypto interface and a clearly marked placeholder, **not a completed Signal Protocol implementation**. Do not send sensitive messages or advertise E2EE as active until the Android client has a reviewed Signal Protocol implementation, authenticated identity-key verification, session reset handling, and security testing.

Do not replace the crypto placeholder with homemade encryption. Integrate the official Signal Protocol implementation and pin a verified library release before enabling message sending.

## Layout

- `server/` — Node.js API, Socket.IO relay, PostgreSQL schema
- `android/` — Kotlin/Jetpack Compose Android starter
- `deploy/` — isolated Docker Compose deployment
- `deploy/nginx-litetalk.example.conf` — optional reverse-proxy example

## Local backend

Requirements: Docker + Docker Compose.

```bash
cd deploy
cp .env.example .env
# Set a long random JWT_SECRET and strong database password.
docker compose up -d --build
docker compose ps
curl http://127.0.0.1:3187/health
```

The service binds to `127.0.0.1:3187` on the host. It does not bind a public port.

## Android

Open `android/` in Android Studio (recent stable version), let Gradle sync, then run on an Android device/emulator. Set `BASE_URL` in `android/app/build.gradle.kts` to your HTTPS API URL before building a release APK.

For a physical Android device, `localhost` means the phone itself. Use your VPS HTTPS hostname, or use `10.0.2.2` only for an Android emulator talking to a host machine.

## VPS deployment safety

This deployment uses:
- a separate Compose project name: `litetalk`
- a separate database volume: `litetalk_pgdata`
- a separate internal Docker network
- host loopback port `127.0.0.1:3187`

It does not modify existing containers, databases, nginx configuration, or firewall rules. Do not run `docker compose down -v`; that would delete LiteTalk's database volume.

Before deploying, inspect existing services and confirm port 3187 is unused. Back up the VPS and database before any future migration.

## API

- `GET /health`
- `POST /api/auth/register` `{ "username": "...", "password": "..." }`
- `POST /api/auth/login` `{ "liteId": "LT-000001", "password": "..." }`
- `GET /api/me` (Bearer token)
- `GET /api/users/:liteId` (Bearer token)
- `POST /api/keys` (Bearer token; publish public identity/prekey bundle)
- `GET /api/keys/:liteId` (Bearer token)
- `POST /api/messages` (Bearer token; opaque encrypted envelope)
- `GET /api/messages/inbox` (Bearer token)

Socket.IO event:
- Client emits `auth` with `{ token }`
- Server emits `message:new` to recipient when sender submits an envelope

## Production checklist before real users

1. Finish and independently review Signal Protocol integration on Android.
2. Add identity-key fingerprint / safety-number verification and key-change warnings.
3. Add encrypted local message database and secure backup strategy.
4. Add device management, session revocation, abuse reporting and account recovery design.
5. Put API behind HTTPS/WSS, configure backups, monitoring, rate limits and retention policy.
6. Perform dependency, infrastructure and application security reviews.
