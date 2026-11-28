"""Keeps secrets out of logs.

Some Google APIs take the key as a URL query parameter, and HTTP errors include the URL in their
message. Every log record (ours, uvicorn's, httpx's) passes through this factory, which masks API
keys and `key=` / `token=` query values before anything is formatted or written.
"""

import logging
import re

# (pattern, replacement): group 1 keeps the parameter name / prefix, the secret becomes ***.
_PATTERNS = (
    (re.compile(r"AIza[0-9A-Za-z_\-]{20,}"), "***"),  # Google API keys
    (re.compile(r"([?&](?:key|token|access_token)=)[^&\s'\"]+", re.IGNORECASE), r"\1***"),
    (re.compile(r"(Bearer )[A-Za-z0-9._\-]{20,}"), r"\1***"),  # Firebase ID tokens
)

_installed = False


def redact(text: str) -> str:
    for pattern, replacement in _PATTERNS:
        text = pattern.sub(replacement, text)
    return text


def install_secret_redaction() -> None:
    global _installed
    if _installed:
        return
    _installed = True
    base_factory = logging.getLogRecordFactory()

    def factory(*args, **kwargs) -> logging.LogRecord:
        record = base_factory(*args, **kwargs)
        message = record.getMessage()
        safe = redact(message)
        if safe != message:
            record.msg, record.args = safe, ()
        return record

    logging.setLogRecordFactory(factory)
    # httpx logs every request URL at INFO; keep it quiet so query-string keys are never even formatted.
    logging.getLogger("httpx").setLevel(logging.WARNING)
