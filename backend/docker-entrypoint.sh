#!/bin/sh
# Apply database migrations, then start the API behind the reverse proxy.
set -e
alembic upgrade head
exec uvicorn app.main:app \
    --host 0.0.0.0 --port 8000 \
    --workers "${WEB_CONCURRENCY:-2}" \
    --proxy-headers --forwarded-allow-ips="*"
