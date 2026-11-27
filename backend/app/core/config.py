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

    # Firebase Admin SDK
    firebase_project_id: str = "bikeride-app-202611"
    firebase_credentials_path: str = ""
    dev_auth_bypass: bool = True

    # Maps provider: "osm" (free OpenStreetMap: Photon + Nominatim + OSRM) or "google"
    maps_provider: str = "osm"
    google_maps_api_key: str = ""
    maps_cache_ttl_seconds: int = 900

    # Domain constants
    default_search_radius_km: float = 30.0
    max_boarding_route_progress_ratio: float = 0.60
    default_eta_multiplier: float = 1.20
    ride_expiry_grace_minutes: int = 30


@lru_cache
def get_settings() -> Settings:
    return Settings()
