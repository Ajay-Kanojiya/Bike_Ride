# BikeRide (`com.bikeride.app`)

A scalable, modular **Compose Multiplatform** (Android 10+ & iOS 16.0+ / iPhone XR+) mobile application and **Python FastAPI + PostgreSQL/PostGIS** backend for hosting and joining group motorcycle rides.

## Architecture

### System overview

```mermaid
flowchart LR
    subgraph Phones["Rider phones (Compose Multiplatform: Android 10+ / iOS 16+)"]
        A["Rider app"]
    end

    subgraph Firebase["Firebase (bikeride-hub-2611)"]
        AUTH["Authentication<br/>phone OTP / email"]
        RTDB[("Realtime Database<br/>live location only")]
        FCM["Cloud Messaging<br/>push alerts"]
    end

    subgraph Backend["FastAPI backend"]
        API["REST API /api/v1<br/>users · rides · invites · maps · kyc"]
    end

    PG[("PostgreSQL + PostGIS<br/>source of truth")]
    MAPS["OpenStreetMap / Google<br/>places · routes"]

    A -- "1 sign in" --> AUTH
    A -- "2 REST + Firebase ID token" --> API
    API -- "verify token" --> AUTH
    API --> PG
    API -- "proxied & cached" --> MAPS
    API -- "Admin SDK: ride members" --> RTDB
    API -- "notifications" --> FCM
    FCM -. push .-> A
    A <== "3 live location (direct, ~100-300 ms)" ==> RTDB
```

| Data | Stored in | Why |
|---|---|---|
| Users, bikes, KYC, rides, routes, boarding points, participants, invites, favorites, notifications | **PostgreSQL + PostGIS** (via FastAPI) | Relational rules, transactions (no overbooking), GiST-indexed 30 km discovery |
| Live position, heading, speed, battery, network, online state | **Firebase Realtime Database** (written by phones) | Real-time push to the group, latest value only, no history kept |
| Sign-in identity | **Firebase Authentication** | Phone OTP / email; backend verifies ID tokens |
| Device settings (voice, units, appearance) | **DataStore** on the phone | Personal, never leaves the device |

### Live location flow

The backend is only involved once per ride session (and on membership changes); every live update goes
phone ↔ Firebase directly, so the API and Postgres add **no latency** to the hot path.

```mermaid
sequenceDiagram
    autonumber
    participant R as Rider app
    participant API as FastAPI
    participant PG as PostgreSQL
    participant DB as Firebase RTDB
    participant G as Other riders

    R->>API: POST /rides/{id}/live-session (Firebase ID token)
    API->>PG: Is caller an approved member?
    API->>DB: Admin SDK: write rideMembers + ride title + rider names
    API-->>R: ride_key, riders_path, my_rider_key
    R->>DB: subscribe riders (WebSocket)
    loop every ~3 s while riding
        R->>DB: update own node {lat, lng, hdg, spd, bat, net, ts}
        DB-->>G: push change (~100-300 ms)
    end
    Note over R,DB: onDisconnect marks the rider offline
    API->>DB: ride ends / rider leaves → delete live data or revoke access
```

**Losing signal mid-ride** (hosted rides and Ride now share this path): navigation keeps running from GPS
with the last route; nothing is queued while offline, so the group simply sees your last position and, after
a real drop, an "offline" marker. On reconnect the app re-arms that marker, sends your current position at
once, retries the live session / ride fetch with backoff, and reroutes if needed.

Realtime Database layout (human-readable keys, see [`database.rules.json`](database.rules.json)):

```text
rideMembers/
  <ride-title-slug>--<rideId>/
    <firebaseUid>: { name, role, icon, color, key: "<name-slug>--<firebaseUid>" }   # written by backend only
liveRides/
  <ride-title-slug>--<rideId>/
    ride:   { id, title, host }                                                     # written by backend only
    riders/
      <name-slug>--<firebaseUid>: { name, lat, lng, hdg, spd, bat, net, sig, online, ts }
```

Security rules: only users listed in `rideMembers/<rideKey>` can read that ride, each rider can write only
the node key the backend assigned them, every field is type/range validated, and `ts` must be the server
time. An editable diagram is in [docs/architecture/live-location.excalidraw](docs/architecture/live-location.excalidraw)
(open at excalidraw.com or with the VS Code Excalidraw extension). Deploy rules with
`firebase deploy --only database --project bikeride-hub-2611`.

### Mobile client modules

```mermaid
flowchart TB
    APP[":composeApp<br/>navigation · bottom bar · Koin"]
    subgraph Features[":feature (never depend on each other)"]
        ON[onboarding] --- AU[auth] --- PR[profile] --- KY[kyc]
        HO[home] --- RN[ride-now] --- HR[host-ride] --- AR[active-ride] --- SE[settings]
    end
    subgraph Core[":core"]
        MO[model] --- CO[common] --- DS[designsystem]
        NE[network] --- DB[database] --- ST[datastore]
        AT[auth] --- LO[location] --- MA[maps] --- RT[realtime]
    end
    APP --> Features --> Core
```

- **Pattern**: feature-per-module Clean Architecture + MVI (`UiState`, `UiIntent`, `UiEffect`); cross-feature
  navigation is wired only in `:composeApp`.
- **Stack**: Koin, type-safe Compose Navigation, Ktor, Room KMP (favorites cache), DataStore, `expect/actual`
  bridges for Firebase Auth/FCM/Realtime Database, location, speech, maps (OSMDroid / MapKit) and QR scanning.
- **`:core:realtime`**: live group channel (Firebase Realtime Database SDK on Android; Swift bridge hook on iOS).
- **Build**: shared Gradle convention plugins in `build-logic/`.

### Backend layout

```text
backend/app/
  api/v1/        HTTP routers (users, rides, maps, kyc) — thin, typed request/response schemas
  services/      business rules: ride_service, realtime_sync (Firebase members), maps_service, notifications, kyc
  repositories/  SQL / PostGIS queries (ST_DWithin discovery, row-locked updates)
  models/        SQLAlchemy models + enums
  schemas/       Pydantic request/response models
  core/          config, database, firebase (single Admin SDK init), security (ID-token auth)
```

Two ways to ride: **Ride now** (`POST /rides/now`: search a place, tap Start, and a private, instant-join ride
starts live from your location; friends join mid-trip with its QR/code) and **Plan a ride** (Host tab: scheduled,
boarding points, public/private).

**Maps provider: Google first, OpenStreetMap automatically.** With a Google key, place search, place
details, addresses and motorcycle routing (`TWO_WHEELER`, traffic-aware) use Google, and Android renders
Google Maps (with live traffic). If Google is unavailable (no key, key rejected, billing/quota issues,
network errors) each part switches to OpenStreetMap on its own: the backend pauses a failing Google API
for 10 min (1 min for transient errors) and serves Photon/Nominatim/Valhalla-motorcycle instead, and the
app swaps to the osmdroid map if a Google map doesn't load within 10 s while online (remembered for an hour).
There is never a car-router fallback. Backend key: `GOOGLE_MAPS_API_KEY` + `MAPS_PROVIDER=google` in
`backend/.env`; app key: `MAPS_API_KEY` in `local.properties` (Maps SDK for Android). iOS still uses Apple Maps.
Each rider picks their own map type (Standard / Satellite / Terrain) from the Layers button or Settings.

Key rules enforced server-side: 30 km GiST `ST_DWithin` discovery (start or boarding point within the
first **60%** of the route) for both the *Upcoming* feed and the *Live* tab of public rides already on the road, Google/OSRM ETA **+20%** default, transactional join/approve/invite with
gender preference and capacity checks (invites reserve seats), one live ride per person at a time (riders
can step out and rejoin or leave; hosts can end or delete), public/private visibility, cancellation alerts to the host, auto-expiring favorites, and the pluggable KYC gate (`REQUIRE_KYC_VERIFICATION`).

## Prerequisites

- **Backend**: Python 3.12+, [`uv`](https://docs.astral.sh/uv/) (or `pip`), Docker & Docker Compose (for PostGIS).
- **Mobile**: JDK 21, Android Studio Ladybug+ (SDK 35), Xcode 16+ (for iOS builds/simulators).
- **Cloud Keys**:
  - Firebase project (Android `google-services.json`, iOS `GoogleService-Info.plist`, backend Admin SDK JSON).
  - Google Maps Platform (Maps SDK for Android/iOS, Places API (New), Routes API).

## Quick Start

### 1. Start PostgreSQL + PostGIS (and Redis)

```bash
docker compose up -d
```

### 2. Run the FastAPI Backend

```bash
cd backend
cp .env.example .env
# Edit .env with your DATABASE_URL, GOOGLE_MAPS_API_KEY, and Firebase settings
# (DEV_AUTH_BYPASS=true allows local testing with header `X-Dev-Firebase-Uid`; it only works when APP_ENV=development)

uv sync --all-extras
uv run alembic upgrade head
uv run uvicorn app.main:app --reload --port 8000
```

Interactive OpenAPI docs are available at `http://localhost:8000/docs` (development only; disabled when
`APP_ENV` is not `development`). Set `FIREBASE_CREDENTIALS_PATH` to a service-account JSON stored outside
the repo to enable token verification, push alerts and live location.

### 3. Run Backend Tests

```bash
cd backend
uv run pytest -v
```

### 4. Build & Test Compose Multiplatform Client

```bash
# Run Android unit tests & assemble debug APK
./gradlew testDebugUnitTest :composeApp:assembleDebug

# Run iOS simulator tests & link framework (macOS with Xcode)
./gradlew iosSimulatorArm64Test :composeApp:linkDebugFrameworkIosSimulatorArm64
```

To open the iOS app in Xcode, open `iosApp/iosApp.xcodeproj` (ensure Google Maps & Firebase packages are configured in Xcode SPM and `GoogleService-Info.plist` is added).

## Deploying to AWS EC2

The backend ships as a Docker image (`backend/Dockerfile`; migrations run on start). `deploy/` holds a
Compose stack with **PostGIS + API + Caddy (automatic HTTPS)** for a single EC2 instance. Step-by-step
guide, including a free `sslip.io` hostname if you have no domain: [deploy/README.md](deploy/README.md).
Point the app at it with `API_BASE_URL_RELEASE=https://<your-host>` in `local.properties`.

## Configuration Notes

- **MVP KYC Bypass**: Controlled by `REQUIRE_KYC_VERIFICATION=false` in `backend/.env`. Setting it to `true` activates mandatory Government ID verification before hosting or joining rides without requiring mobile app architectural changes.
- **Active ride**: `:feature:active-ride` provides per-rider turn-by-turn navigation (auto-zoom, reroute, voice), the live group map, rider telemetry and a digital speed badge (a host's first "Start navigation" on a planned ride also starts it for the group); live data flows through Firebase Realtime Database as described above.

See [AGENTS.md](./AGENTS.md) for detailed architecture and contribution rules.
