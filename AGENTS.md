# AGENTS.md — Engineering & Architecture Governance

This file defines mandatory architectural, performance, scalability, and code-quality standards for all human and AI contributors working on **BikeRide** (`com.bikeride.app`).

---

## 1. Repository Topology

```text
BikeRide/
├── backend/              # Python 3.12 + FastAPI + SQLAlchemy 2.0 + PostGIS + Firebase Admin
├── build-logic/          # Gradle convention plugins (single source of KMP/Compose build config)
├── composeApp/           # Android (API 29+) & iOS (16.0+ / iPhone XR+) application shell + Root Nav + Koin DI
├── iosApp/               # Thin Xcode/Swift wrapper (Firebase iOS SDK, Google Maps iOS SDK, CoreLocation)
├── core/                 # Shared client infrastructure (no feature-to-feature coupling)
│   ├── common/           # AppResult, Dispatchers, Clock/Time utilities, Validation
│   ├── model/            # Pure Kotlin immutable domain models (shared across features & core)
│   ├── designsystem/     # Material 3 theme, reusable Compose components, vector assets
│   ├── network/          # Ktor HttpClient, Firebase Bearer interceptor, API contracts & DTOs
│   ├── database/         # Room KMP local persistence + auto-pruning expired Favorites DAO
│   ├── datastore/        # Key-value preferences (onboarding flag, filter defaults)
│   ├── auth/             # expect/actual Firebase Auth (Phone OTP & Email) + Push token bridge
│   ├── location/         # expect/actual GPS coordinates & permission bridge
│   └── maps/             # expect/actual RideRouteMapView (GoogleMap Android / GMSMapView iOS)
└── feature/              # Isolated vertical feature modules (Clean Architecture + MVI)
    ├── onboarding/       # First-run vector carousel
    ├── auth/             # Sign-in / Sign-up (Phone OTP + Email)
    ├── profile/          # Mandatory profile completion (Phone, Name, Age, Gender, Bike(s))
    ├── kyc/              # Pluggable Govt-ID KYC gate (MVP bypassable via remote config)
    ├── home/             # Landing page: 30km discovery, Places search, filters, Ride detail, Favorites
    ├── host-ride/        # Host ride flow: route, mid-route boarding points (<=60% route), +20% ETA
    ├── ride-now/         # On-the-spot trip: search → Start → live private ride, riders join via QR/code
    └── settings/         # App settings, KYC status, Sign Out
```

---

## 2. Core Engineering Principles

### 2.1 Zero Unnecessary Redundancy
- **Build configuration**: Never duplicate Android/iOS/Compose compiler configuration across feature `build.gradle.kts` files. Always apply convention plugins from `build-logic` (`bikeride.kmp.library`, `bikeride.kmp.feature`).
- **UI components**: Shared visual elements (Ride tiles, Gender breakdown pills, Boarding point chips, Places search bars, primary buttons) MUST live in `:core:designsystem`.
- **Intentional Denormalization Only**: Data duplication is forbidden unless explicitly documented for measurable read/memory gains (e.g., `approved_*_count` columns on `rides` maintained atomically under `SELECT ... FOR UPDATE` to avoid `GROUP BY` joins across every feed tile).

### 2.2 Readability & Simplicity
- Prefer small, single-responsibility files and explicit, self-documenting names over clever abstractions.
- Avoid deep inheritance hierarchies; prefer composition and small interfaces.
- Every public API boundary (FastAPI router, Repository interface, ViewModel MVI contract) must have explicit types — no untyped `dict[str, Any]` or `Map<String, Any>` leaking across layers.

### 2.3 Modularity & Strict Dependency DAG
- `:feature:*` modules MUST NEVER depend on another `:feature:*` module.
- Cross-feature navigation is wired strictly in `:composeApp` via typed navigation routes and callback lambdas.
- Cross-cutting domain gates (e.g., `KycGatePolicy` required before Join/Host) are exposed through `:core:model` / `:feature:kyc` contracts without coupling `:feature:home` or `:feature:host-ride` to KYC UI internals.

### 2.4 Performance, Efficiency & Memory Safety
- **Compose Multiplatform**:
  - Mark UI state data classes `@Immutable` or use immutable collections so Compose skips unchanged subtrees.
  - Always provide stable `key = { it.id }` and `contentType` in `LazyColumn` / `LazyRow`.
  - Never perform I/O, JSON decoding, or heavy sorting inside `@Composable` bodies.
  - Cancel/collect flows lifecycle-safely (`collectAsStateWithLifecycle`) and expose one-off navigation/toast events via `Channel` (`SharedFlow` / `Flow<Effect>`), never sticky state flags.
- **FastAPI & PostgreSQL/PostGIS**:
  - All spatial radius queries (`30km` default) MUST execute in PostgreSQL using GiST-indexed `ST_DWithin` on `geography(Point, 4326)`. Never fetch unbounded rows and compute Haversine distance in Python.
  - Always use async I/O (`asyncpg`, `httpx.AsyncClient`), connection pooling, and explicit query limits/pagination.
  - All capacity-sensitive mutations (joining a ride, approving a join request, cancelling a ride) MUST execute inside a database transaction with row-level locking (`SELECT ... FOR UPDATE`) to prevent overbooking races.
  - Proxy all Google Places & Routes calls through the backend with TTL caching and session tokens to protect credentials and control billing.

---

## 3. Domain Invariants (Never Break These)

1. **Target Platforms**: Android 10+ (`minSdk = 29`) and iOS 16.0+ (covering iPhone XR and newer).
2. **Mandatory Profile Fields**: Users may authenticate with either Phone OTP or Email, but MUST provide a valid `phone_number`, `full_name`, `age` (>= 18), `gender` (`MALE`, `FEMALE`, `NON_BINARY`, `OTHER`), and at least one motorcycle (`UserBike`) before hosting or joining rides.
3. **KYC Gate (MVP Bypass)**: Joining and hosting rides MUST pass through `KycGatePolicy`. When `REQUIRE_KYC_VERIFICATION=false` (MVP default), the policy returns `Allowed(bypassed = true)`. Do not bypass or delete the check call sites.
4. **60% Route Join/Boarding Cutoff**:
   - Mid-route boarding points MUST lie within the first **60%** of the route (`route_progress_ratio <= 0.60`).
   - 30km nearby discovery matches rides where `start_location` OR an eligible boarding point (`route_progress_ratio <= 0.60`) lies within the search radius.
   - Riders cannot join a ride past 60% of its route.
5. **Default Estimated Journey Time**: If a host does not enter a custom journey duration, default to `ceil(google_duration_seconds * 1.20)` (+20% buffer for group pacing).
6. **Cancellation Alerts**: Whenever a rider cancels a joined or pending ride, the backend MUST record a notification and dispatch an FCM/APNs push alert to the host.
7. **Auto-Expiring Favorites**: Expired or non-`SCHEDULED` rides MUST be excluded from Favorites queries and actively pruned both in PostgreSQL and in local Room KMP storage.
8. **MVP Part 2 Readiness**: Preserve `RideStatus.IN_PROGRESS`, `route_progress_ratio`, and participant roles so live ride start, GPS tracking, and group SOS/telemetry plug into a new `:feature:active-ride` module without breaking existing schemas or APIs.

---

## 4. Client MVI Pattern Standard

Every feature screen follows this exact contract:
- `*UiState`: Immutable snapshot rendered by the stateless `*Screen(state, onIntent)` composable.
- `*UiIntent`: Sealed interface of user actions dispatched to the ViewModel.
- `*UiEffect`: Sealed interface of one-off side effects (navigation, snackbar/toast) emitted via `Channel(Channel.BUFFERED)`.
- `*ViewModel`: Owns `StateFlow<UiState>`, delegates business rules to repositories/use-cases, catches domain `AppError` cleanly, and never holds Android `Context` or iOS `UIViewController`.

---

## 5. Verification Checklist Before Completing Changes

- **Backend**: `cd backend && uv run pytest -v` passes with zero warnings on spatial, concurrency, cancellation, KYC, and favorite-pruning tests.
- **KMP Client**: `./gradlew testDebugUnitTest` (and `iosSimulatorArm64Test` on macOS with Xcode) compiles and passes.
- **No Secrets Committed**: Never commit `google-services.json`, `GoogleService-Info.plist`, Firebase Admin service account JSON, or Google Maps API keys. Use `.env.example` / `local.properties`.
