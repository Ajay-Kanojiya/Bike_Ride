# BikeRide (`com.bikeride.app`)

A scalable, modular **Compose Multiplatform** (Android 10+ & iOS 16.0+ / iPhone XR+) mobile application and **Python FastAPI + PostgreSQL/PostGIS** backend for hosting and joining group motorcycle rides.

## Architecture Overview

- **Mobile Client (KMP + Compose Multiplatform)**:
  - **Targets**: Android (`minSdk = 29`, Android 10+) and iOS (`16.0+`, covering iPhone XR and newer).
  - **Pattern**: Feature-per-module Clean Architecture + MVI (`UiState`, `UiIntent`, `UiEffect`).
  - **Stack**: Koin DI, Type-Safe Compose Navigation, Ktor Client, Room KMP (offline cache & auto-expiring favorites), DataStore Preferences, native `expect/actual` bridges for Firebase Auth/FCM, Location, and Google Maps SDK.
  - **Build Tooling**: Shared Gradle Convention Plugins under `build-logic/` to eliminate build script duplication.
- **Backend (`backend/`)**:
  - **Stack**: Python 3.12, FastAPI, SQLAlchemy 2.0 (async), GeoAlchemy2 + PostGIS 3.4, Alembic, Pydantic v2, Firebase Admin SDK (JWT Auth & FCM/APNs push alerts), `httpx` (Google Places & Routes API proxy with caching).
  - **Key Capabilities**:
    - GiST-indexed `ST_DWithin` geospatial discovery (30km default radius) matching ride start points and mid-route boarding points within the first **60%** of the route.
    - Automatic **Google ETA + 20%** journey time calculation (overridable by the host).
    - Race-free transactional joining/approval with mandatory gender tracking (`MALE`, `FEMALE`, `NON_BINARY`, `OTHER`) and host gender preference enforcement.
    - Host push + in-app alerts on join requests and cancellations.
    - Auto-expiring Favorites that vanish and prune automatically once rides expire.
    - Pluggable KYC verification gate (bypassed in MVP via `REQUIRE_KYC_VERIFICATION=false`).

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
# (DEV_AUTH_BYPASS=true allows local testing with header `X-Dev-Firebase-Uid`)

uv sync --all-extras
uv run alembic upgrade head
uv run uvicorn app.main:app --reload --port 8000
```

Interactive OpenAPI docs are available at `http://localhost:8000/docs`.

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

## Configuration Notes

- **MVP KYC Bypass**: Controlled by `REQUIRE_KYC_VERIFICATION=false` in `backend/.env`. Setting it to `true` activates mandatory Government ID verification before hosting or joining rides without requiring mobile app architectural changes.
- **MVP Part 2 (Active Ride)**: `RideStatus.IN_PROGRESS`, `route_progress_ratio` (`<= 0.60` boarding cutoff), and modular navigation boundaries are already established so live ride tracking plugs directly into a future `:feature:active-ride` module.

See [AGENTS.md](./AGENTS.md) for detailed architecture and contribution rules.
