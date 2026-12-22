# Deploying LendFlow

Every push to `main` runs [`.github/workflows/ci-cd.yml`](../.github/workflows/ci-cd.yml):

1. **Test.** Backend JUnit + Testcontainers, frontend lint, Vitest and build.
2. **Images.** Build both images, tag them with the commit SHA and `latest`, push to GHCR
   (`ghcr.io/ikechiu/lendflow-backend`, `ghcr.io/ikechiu/lendflow-frontend`).
3. **Deploy.** Copy `docker-compose.yml` and `deploy.sh` to the server and run
   `deploy.sh <sha>` (`docker compose pull && docker compose up -d`). Flyway migrates on startup.
4. **Verify.** Poll `https://lendflow.ikechi.dev/api/health` for 60 s. If it never reports `UP`,
   run `deploy.sh --rollback` to return to the previous SHA, and fail the job.

Pull requests run step 1 only.

## One-time setup

Do these once before the first push that should deploy.

### 1. GitHub repository settings

**Secrets** (Settings → Secrets and variables → Actions → Secrets):

| Secret | Value |
|---|---|
| `SSH_HOST` | ikechi-prod's IP address or host name (not proxied through Cloudflare) |
| `SSH_USER` | SSH user that can run `docker` (in the `docker` group) |
| `SSH_KEY` | Private key of a dedicated deploy key pair (`ssh-keygen -t ed25519 -C lendflow-deploy -f lendflow_deploy`) |
| `SSH_KNOWN_HOSTS` | Output of `ssh-keyscan -t ed25519 <SSH_HOST>`, so the runner can verify the host |

**Variables** (optional; same page → Variables):

| Variable | Default |
|---|---|
| `DEPLOY_PATH` | `/opt/apps/lendflow` |
| `DEPLOY_PORT` | `22` |

The deploy job uses a `production` environment. GitHub creates it on the first run; you can
add required reviewers to it later.

### 2. Server (ikechi-prod)

```bash
# Deploy key: allow the pipeline to log in
cat lendflow_deploy.pub >> ~/.ssh/authorized_keys

# App folder and secrets
sudo mkdir -p /opt/apps/lendflow && sudo chown "$USER" /opt/apps/lendflow
cp .env.example /opt/apps/lendflow/.env && chmod 600 /opt/apps/lendflow/.env   # then fill it in

# Database and user in the shared Postgres 16 container
docker exec -it <postgres-container> psql -U postgres \
  -c "CREATE USER lendflow WITH PASSWORD '<strong password>';" \
  -c "CREATE DATABASE lendflow OWNER lendflow;"

# Find the Docker network the Postgres container is on; put it in .env as DB_NETWORK
docker inspect <postgres-container> --format '{{range $k, $v := .NetworkSettings.Networks}}{{$k}} {{end}}'
```

In `/opt/apps/lendflow/.env`, set `DB_NETWORK` to that network and make the host in
`SPRING_DATASOURCE_URL` the Postgres container's name.

**Profile config.** `application-prod.properties` and `application-demo.properties` are not in
git, the jar or the image. The server keeps its own copies, which Compose mounts at `/app/config`:

```bash
mkdir -p /opt/apps/lendflow/config && chmod 700 /opt/apps/lendflow/config
# copy deploy/config/*.example from the repo, drop the .example suffix, fill in values
scp deploy/config/application-prod.properties.example  prod:/opt/apps/lendflow/config/application-prod.properties
scp deploy/config/application-demo.properties.example  prod:/opt/apps/lendflow/config/application-demo.properties
```

Variables in `.env` take precedence over these files. Locally, keep your own copies in
`backend/src/main/resources/` (git-ignored) so `bootRun` and tests pick them up.

**JWT secret.** The backend will not start under the `prod` profile without `APP_AUTH_JWT_SECRET`
in `.env` (at least 32 characters). Generate one on the server and append it:

```bash
echo "APP_AUTH_JWT_SECRET=$(openssl rand -base64 48)" >> /opt/apps/lendflow/.env
```

Changing it signs everyone out of their current access token; refresh cookies keep working, so
browsers recover on their next refresh.

**Image access.** GHCR packages are private by default. Either make both packages public after
the first push (GitHub → Packages → package settings → Change visibility), or log the server in
once with a token that has only `read:packages`:

```bash
echo <token> | docker login ghcr.io -u ikechiU --password-stdin
```

Until one of these is done, the first deploy fails at `docker compose pull`.

### 3. Host Nginx and Cloudflare

```bash
sudo cp nginx/lendflow.ikechi.dev.conf /etc/nginx/sites-available/
sudo ln -s /etc/nginx/sites-available/lendflow.ikechi.dev.conf /etc/nginx/sites-enabled/
sudo nginx -t && sudo systemctl reload nginx
```

In Cloudflare: a proxied DNS record for `lendflow`, a cache rule that bypasses `/api/*` and
caches `/assets/*`, and no WAF rule or bot challenge on `/api/v1/webhooks/stripe`.

### 4. Error reports (Sentry)

Optional: without these settings nothing is reported. Sentry's free plan is enough. Create two
projects at [sentry.io](https://sentry.io), one **Spring Boot** and one **Browser JavaScript**, and
copy each one's DSN (Project settings → Client Keys).

| Project | Where its DSN goes | Takes effect |
|---|---|---|
| Backend | `SENTRY_DSN=` in `/opt/apps/lendflow/.env` | After `IMAGE_TAG=$(cat .current-tag) docker compose up -d backend`, or the next deploy |
| Frontend | GitHub repository **variable** `SENTRY_DSN_FRONTEND` (Settings → Secrets and variables → Actions → Variables). It ends up in public JavaScript, so it is not a secret | On the next deploy, because it is built into the page |

Paste each DSN without quotes around it. GitHub keeps them as part of the value, and the page then
reports nothing.

The Content-Security-Policy in the Nginx site already allows `*.sentry.io`. Reports carry the commit
they came from, and never names, emails, IP addresses, headers, request bodies or query strings. The
backend sends at most 30 an hour, a page at most 5.

**Check the frontend:** on the live site, open the browser console and run the line below. An issue
named "Sentry test" appears within a minute (an ad blocker may stop it).

```js
setTimeout(() => { throw new Error('Sentry test') })
```

**Check the backend DSN,** on the server:

```bash
cd /opt/apps/lendflow
SENTRY_DSN=$(grep '^SENTRY_DSN=' .env | cut -d= -f2- | tr -d "\"'") docker run --rm -e SENTRY_DSN getsentry/sentry-cli send-event -m "Backend test"
```

### 5. Uptime

[`uptime.yml`](../.github/workflows/uptime.yml) runs [`uptime.sh`](uptime.sh) from
GitHub: the API and database are up, the landing page and its script load, and the API prices a loan
correctly. Each check is retried for about 3 minutes, so a deploy doesn't raise an alarm. It needs no
setup. When it fails, GitHub emails whoever last changed the schedule, if their GitHub notifications
include failed Actions runs.

It is scheduled every 15 minutes, but GitHub skips most of those: expect a handful of runs a day. It
also pauses the schedule after 60 days without a commit (re-enable under Actions → Uptime). For a check every minute that never pauses, add an uptime monitor in Sentry, which
includes one on the free plan:

1. Open [sentry.io/monitors/new](https://sentry.io/monitors/new/) and choose **Uptime**.
2. URL `https://lendflow.ikechi.dev/api/health`, interval 1 minute, failure tolerance 3.
3. Add an alert on it that emails you.

Sentry may create a monitor for the home page by itself. Change that one's URL instead, since it
uses the free slot.

## Operating

```bash
cd /opt/apps/lendflow
cat .current-tag .previous-tag     # what is running, what a rollback returns to
./deploy.sh --rollback             # manual rollback
./deploy.sh <sha>                  # redeploy a specific commit
docker compose logs -f backend
```
