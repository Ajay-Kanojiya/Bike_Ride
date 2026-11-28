# Deploying the BikeRide backend on AWS EC2 (Docker)

One small EC2 instance runs three containers:

```text
Phone app ──HTTPS──▶ Caddy :443 (auto Let's Encrypt) ──▶ api :8000 (FastAPI) ──▶ db :5432 (PostGIS)
                     the only public service             private                  private, data in a volume
```

Live location still goes phone ↔ Firebase Realtime Database directly; the server only needs the
Firebase Admin key. Migrations run automatically every time the API container starts.

## 1. Create the server

1. **EC2 → Launch instance**
   - AMI: **Ubuntu Server 24.04 LTS** (x86_64 or arm64 both work)
   - Type: **t3.small** (2 GB RAM). t3.micro works for testing if you add swap (step 3).
   - Region: **ap-south-1 (Mumbai)**, close to riders and to the Firebase database (asia-southeast1)
   - Storage: 20 GB gp3
   - Key pair: create/download one for SSH
2. **Security group** (inbound):
   | Port | Source | Why |
   |---|---|---|
   | 22 | **My IP** only | SSH |
   | 80 | 0.0.0.0/0, ::/0 | Let's Encrypt + redirect to HTTPS |
   | 443 | 0.0.0.0/0, ::/0 | The API |

   Do **not** open 8000 or 5432; they stay inside Docker.
3. **Elastic IP**: EC2 → Elastic IPs → Allocate → Associate with the instance (the IP must not change,
   because the app and the certificate use it).
4. **Hostname** (needed for HTTPS):
   - Own a domain? Add an `A` record, e.g. `api.yourdomain.com → <Elastic IP>`.
   - No domain? Use **sslip.io** (free, no setup): Elastic IP `13.234.10.20` →
     `13-234-10-20.sslip.io`. Let's Encrypt issues a real certificate for it.

## 2. Install Docker on the server

```bash
ssh -i your-key.pem ubuntu@<Elastic IP>
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker ubuntu && exit        # log out/in so the group applies
# Optional on t3.micro: 2 GB swap
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile \
  && sudo swapon /swapfile && echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

## 3. Get the code and secrets onto the server

```bash
# On the server (private repo: add the server's SSH key as a read-only deploy key on GitHub first)
git clone git@github.com:Chaanucodes/Bike_Ride.git && cd Bike_Ride/deploy
cp .env.example .env && chmod 600 .env
nano .env        # set API_DOMAIN, a strong POSTGRES_PASSWORD (openssl rand -base64 24 | tr -d '/+='),
                 # and the SERVER Google key (see "Keys" below)
mkdir -p secrets && chmod 700 secrets
```

From **your Mac**, copy the Firebase Admin key (never commit it):

```bash
scp -i your-key.pem ~/.config/bikeride/firebase-admin.json \
    ubuntu@<Elastic IP>:~/Bike_Ride/deploy/secrets/firebase-admin.json
# Readable only by the API container's user (uid 10001), nobody else on the server
ssh -i your-key.pem ubuntu@<Elastic IP> \
  'sudo chown 10001:10001 ~/Bike_Ride/deploy/secrets/firebase-admin.json && sudo chmod 400 ~/Bike_Ride/deploy/secrets/firebase-admin.json'
```

## 4. Start it

```bash
cd ~/Bike_Ride/deploy
docker compose up -d --build
docker compose ps                       # api and db should become "healthy"
docker compose logs -f api caddy        # migrations + "Uvicorn running", then the certificate
curl https://<API_DOMAIN>/health        # {"status":"ok",...}
```

The first start takes a minute while Caddy gets the certificate (port 80 must be reachable and the
hostname must already point at the Elastic IP).

## 5. Point the app at the server

In `local.properties` on your Mac:

```properties
# Release builds use this; debug builds keep using API_BASE_URL (your local backend)
API_BASE_URL_RELEASE=https://13-234-10-20.sslip.io
# Or make every build use the server:
# API_BASE_URL=https://13-234-10-20.sslip.io
```

Then rebuild and install (`./gradlew :composeApp:assembleDebug` or a signed release build). HTTPS needs
no extra Android network settings, and Firebase sign-in / live location need no changes.

## Updating

```bash
cd ~/Bike_Ride && git pull && cd deploy && docker compose up -d --build
```

New migrations apply automatically when the API restarts.

## Backups

```bash
# Daily dump at 02:30 (keep a copy off the server too, e.g. S3)
mkdir -p ~/backups && (crontab -l 2>/dev/null; echo '30 2 * * * cd ~/Bike_Ride/deploy && docker compose exec -T db pg_dump -U bikeride -Fc bikeride > ~/backups/bikeride-$(date +\%F).dump') | crontab -
# Restore
docker compose exec -T db pg_restore -U bikeride -d bikeride --clean < ~/backups/bikeride-YYYY-MM-DD.dump
```

## Troubleshooting

| Symptom | Fix |
|---|---|
| `https://…` fails, Caddy logs show ACME errors | Port 80/443 open in the security group? Hostname resolves to the Elastic IP? |
| API container restarts | `docker compose logs api`, usually a wrong `POSTGRES_PASSWORD` after the volume was created, or a missing `secrets/firebase-admin.json` |
| App shows "Can't reach BikeRide" | `API_BASE_URL(_RELEASE)` must be the `https://` hostname, and the app rebuilt |
| Sign-in works but every call is 401 | Server clock drift: `timedatectl` should show NTP synchronized |

Security defaults: production disables the dev auth bypass and the `/docs` pages, and only Caddy is
exposed. Keep SSH limited to your IP.

## Security checklist (keys and secrets)

**Where each secret lives (never in git, never in the Docker image):**

| Secret | Location | Exposure |
|---|---|---|
| Google **server** key (`GOOGLE_MAPS_API_KEY`) | `deploy/.env` on EC2 (chmod 600) | Server only |
| Firebase Admin service account | `deploy/secrets/firebase-admin.json` (uid 10001, chmod 400, mounted read-only) | Server only |
| Postgres password | `deploy/.env` | Server only; the DB port is not published |
| SMTP password | `deploy/.env` | Server only |
| Google **Android** key (`MAPS_API_KEY`) | `local.properties` → built into the APK | **Public**: anyone can unpack the app |
| Firebase client config (`google-services.json`) | built into the APK | **Public by design**: data is protected by Auth + database rules |
| Release signing keystore (`*.jks`) | your Mac / password manager | Never commit (git-ignored) |

**Keys: use two separate Google keys** (Google Cloud Console → APIs & Services → Credentials):

1. **Server key** → `GOOGLE_MAPS_API_KEY` in `deploy/.env`
   - Application restriction: **IP addresses** → your Elastic IP
   - API restriction: **Routes API, Places API (New), Geocoding API** only
2. **Android key** → `MAPS_API_KEY` in `local.properties`
   - Application restriction: **Android apps** → package `com.bikeride.app` + your signing certificate SHA-1
     (`./gradlew :composeApp:signingReport`; add both the debug and release SHA-1)
   - API restriction: **Maps SDK for Android** only

   The build prints a warning if both are the same key. A shared key inside the APK would let anyone call
   the paid Routes/Places/Geocoding APIs on your bill.
3. **Firebase key** (in `google-services.json`): restrict it to the Android app (package + SHA-1) and the
   Firebase APIs it needs (Identity Toolkit, Firebase Installations, Realtime Database, FCM).
4. **Budget guard:** set a monthly **budget alert** and per-API **daily quotas** (APIs & Services → each API →
   Quotas) so a leaked or abused key can't run up a bill.

**If a key was ever shared** (chat, screenshot, commit, even a local commit): rotate it. Create the new
restricted key, update `deploy/.env` / `local.properties`, redeploy, then delete the old key.

**Firebase hardening:**
- Authentication → Settings: enable **Email enumeration protection**; keep only your domain(s) in Authorized domains.
- **App Check** (Play Integrity) for Realtime Database and Auth, so only the genuine app can call them.
- Realtime Database rules are deployed from `/database.rules.json` (members-only reads, own-node writes, validated fields).
- Keep the service account's roles minimal and rotate its key yearly (IAM → Service accounts → Keys).

**Already enforced by the code:**
- Production disables the dev auth bypass and `/docs`; every API route needs a Firebase ID token from a
  verified account; the API and database are reachable only through Caddy over HTTPS.
- Logs mask Google keys, `key=` / `token=` URL values and bearer tokens.
- `.dockerignore` keeps `.env`, local databases and tests out of the image; `deploy/.gitignore` keeps `.env` and `secrets/` out of git.

**Before pushing to GitHub:** don't use `git push --mirror` (it would also push IDE checkpoint refs such as
`refs/agents/*`, which can contain old file versions). The root `.gitignore` covers env files, Firebase/Google
credentials, signing keys, local databases and APKs. In every new clone, run `git config core.hooksPath .githooks`
once to enable the pre-commit hook, which blocks secret files and `AIza…`/private-key content even with `git add -f`.
Optional extra safety: `brew install gitleaks && gitleaks detect`.

**On the server:** SSH only from your IP with a key (no passwords), turn on Ubuntu unattended security
updates (`sudo apt install unattended-upgrades`), use IMDSv2 on the instance, and keep backups encrypted
(e.g. S3 with SSE).
