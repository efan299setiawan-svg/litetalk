# Deployment on Elderberry (safe staged procedure)

Do not run the install until you have SSH access and have inspected the current VPS.

1. Upload/extract this folder to `/opt/litetalk`.
2. Inspect current listeners and containers:
   ```bash
   ss -ltnup
   docker ps --format 'table {{.Names}}\t{{.Ports}}'
   docker compose ls
   ```
3. Confirm port `3187` is unused. The compose file binds only to `127.0.0.1`.
4. Create secrets:
   ```bash
   cd /opt/litetalk/deploy
   cp .env.example .env
   openssl rand -hex 32
   ```
   Put separate random values into `POSTGRES_PASSWORD` and `JWT_SECRET`.
   Restrict permissions: `chmod 600 .env`.
5. Start only this project:
   ```bash
   docker compose -p litetalk up -d --build
   ```
6. Check:
   ```bash
   docker compose -p litetalk ps
   curl -fsS http://127.0.0.1:3187/health
   docker compose -p litetalk logs --tail=80
   ```
7. Do not alter nginx until a domain and HTTPS certificate are ready. Review the example config and existing nginx vhosts first.

Rollback without deleting data:
```bash
cd /opt/litetalk/deploy
docker compose -p litetalk stop
```
To restart:
```bash
docker compose -p litetalk up -d
```
Never use `down -v` unless you explicitly intend to permanently delete LiteTalk's database volume.
