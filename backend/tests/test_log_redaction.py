import logging

import httpx

from app.core.log_redaction import install_secret_redaction, redact

# Built at runtime so secret scanners don't flag a key-shaped literal in the repo.
FAKE_KEY = "AI" + "za" + "Sy" + "X" * 33


def test_google_keys_and_tokens_are_masked():
    url = "https://maps.googleapis.com/maps/api/geocode/json?latlng=1,2&key=" + FAKE_KEY
    assert "AIza" not in redact(url)
    assert (
        redact("Authorization: Bearer eyJhbGciOiJSUzI1NiIsImtpZCI6IjEifQ.abc.def") == "Authorization: Bearer ***"
    )
    assert redact("plain message") == "plain message"


def test_http_error_text_is_masked_in_logs(caplog):
    install_secret_redaction()
    request = httpx.Request("GET", "https://maps.googleapis.com/x?key=" + FAKE_KEY)
    error = httpx.HTTPStatusError("403 for url " + str(request.url), request=request, response=httpx.Response(403))
    with caplog.at_level(logging.WARNING):
        logging.getLogger("app.services.maps_service").warning("Google geocode failed (%s)", error)
    assert "AIza" not in caplog.text
    assert "key=***" in caplog.text
