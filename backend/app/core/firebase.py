"""Single place that initialises the Firebase Admin SDK (auth verification, push, Realtime Database)."""

import logging
from functools import lru_cache

import firebase_admin
from firebase_admin import credentials

from app.core.config import Settings

logger = logging.getLogger(__name__)


@lru_cache(maxsize=1)
def _initialise(credentials_path: str, project_id: str, database_url: str) -> firebase_admin.App | None:
    if not credentials_path:
        return None
    try:
        return firebase_admin.initialize_app(
            credentials.Certificate(credentials_path),
            options={"projectId": project_id, "databaseURL": database_url},
        )
    except Exception as exc:  # pragma: no cover - depends on external credentials
        logger.error("Firebase Admin SDK could not be initialised: %s", exc)
        return None


def get_firebase_app(settings: Settings) -> firebase_admin.App | None:
    """Returns the Admin app, or None when no service-account credentials are configured."""
    return _initialise(
        settings.firebase_credentials_path,
        settings.firebase_project_id,
        settings.firebase_database_url,
    )
