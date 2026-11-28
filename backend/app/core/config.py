from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_env: str = "development"
    app_name: str = "BikeRide API"
    api_v1_prefix: str = "/api/v1"

    database_url: str = "postgresql+asyncpg://bikeride:bikeride_dev@localhost:5432/bikeride"

    # KYC verification gate — bypassed in MVP by default
    require_kyc_verification: bool = False

    # Firebase (Admin SDK credentials live outside the repo; see .env.example)
    firebase_project_id: str = "bikeride-hub-2611"
    firebase_credentials_path: str = ""
    firebase_database_url: str = "https://bikeride-hub-2611-default-rtdb.asia-southeast1.firebasedatabase.app"

    # Local testing only: accept `X-Dev-Firebase-Uid` instead of a Firebase ID token.
    # Ignored unless APP_ENV=development, so it can never be enabled in production by accident.
    dev_auth_bypass: bool = False

    # Maps provider: "osm" (free OpenStreetMap: Photon + Nominatim search, Valhalla motorcycle routing) or "google"
    maps_provider: str = "osm"
    google_maps_api_key: str = ""
    maps_cache_ttl_seconds: int = 900

    # Branded auth emails (verification / password reset). When SMTP is unset the app falls back to
    # Firebase's default emails, whose templates Firebase doesn't allow customizing.
    smtp_host: str = ""
    smtp_port: int = 587
    smtp_username: str = ""
    smtp_password: str = ""
    mail_from: str = ""

    # Domain constants
    default_search_radius_km: float = 30.0
    max_boarding_route_progress_ratio: float = 0.60
    default_eta_multiplier: float = 1.20
    ride_expiry_grace_minutes: int = 30

    @property
    def is_development(self) -> bool:
        return self.app_env.lower() == "development"

    @property
    def custom_auth_emails_enabled(self) -> bool:
        return bool(self.smtp_host and self.smtp_username and self.smtp_password)

    @property
    def allow_dev_auth(self) -> bool:
        return self.is_development and self.dev_auth_bypass


@lru_cache
def get_settings() -> Settings:
    return Settings()
