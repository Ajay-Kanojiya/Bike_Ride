"""Branded verification / password-reset emails.

Firebase doesn't allow customizing its own auth email templates for this project, so the backend
generates the secure action link with the Admin SDK and sends our own HTML email over SMTP. The
link still lands on Firebase's action page, so verification and reset behave exactly as before.
"""

import asyncio
import html
import logging
import smtplib
import time
from email.message import EmailMessage
from email.utils import parseaddr
from pathlib import Path

from firebase_admin import auth as firebase_auth

from app.core.config import Settings
from app.core.firebase import get_firebase_app

logger = logging.getLogger(__name__)

_TEMPLATE_DIR = Path(__file__).resolve().parent.parent / "templates" / "email"
# One email per address per minute: stops accidental double taps and simple abuse of the public reset endpoint.
_RESEND_COOLDOWN_SECONDS = 60.0


class AuthEmailService:
    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._last_sent: dict[str, float] = {}

    @property
    def enabled(self) -> bool:
        return self._settings.custom_auth_emails_enabled and get_firebase_app(self._settings) is not None

    async def send_verification(self, email: str) -> bool:
        """Returns False when throttled; raises if email isn't configured."""
        return await self._send(
            email,
            kind="verify",
            subject="Verify your email to start riding with BikeRide",
            template="verify-email.html",
            make_link=firebase_auth.generate_email_verification_link,
        )

    async def send_password_reset(self, email: str) -> bool:
        """Sends only if the account exists; callers always answer the same way (no account probing)."""
        try:
            await asyncio.to_thread(firebase_auth.get_user_by_email, email, get_firebase_app(self._settings))
        except firebase_auth.UserNotFoundError:
            logger.info("Password reset requested for an unknown email")
            return False
        return await self._send(
            email,
            kind="reset",
            subject="Reset your BikeRide password",
            template="reset-password.html",
            make_link=firebase_auth.generate_password_reset_link,
        )

    async def _send(self, email: str, *, kind: str, subject: str, template: str, make_link) -> bool:
        if not self.enabled:
            raise RuntimeError("Branded auth emails are not configured (SMTP / Firebase Admin).")
        key = f"{kind}:{email.lower()}"
        now = time.monotonic()
        if now - self._last_sent.get(key, -_RESEND_COOLDOWN_SECONDS) < _RESEND_COOLDOWN_SECONDS:
            return False
        self._last_sent[key] = now

        link = await asyncio.to_thread(make_link, email, None, get_firebase_app(self._settings))
        body_html = render_template(template, email=email, link=link)
        text = (
            f"{subject}\n\nOpen this link to continue:\n{link}\n\nIf you didn't request this, ignore this email."
        )
        await asyncio.to_thread(self._deliver, email, subject, text, body_html)
        return True

    def _deliver(self, to: str, subject: str, text: str, body_html: str) -> None:
        s = self._settings
        sender = s.mail_from or f"BikeRide <{s.smtp_username}>"
        msg = EmailMessage()
        msg["Subject"] = subject
        msg["From"] = sender
        msg["To"] = to
        msg["Reply-To"] = parseaddr(sender)[1] or s.smtp_username
        msg.set_content(text)
        msg.add_alternative(body_html, subtype="html")
        with smtplib.SMTP(s.smtp_host, s.smtp_port, timeout=15) as smtp:
            smtp.starttls()
            smtp.login(s.smtp_username, s.smtp_password)
            smtp.send_message(msg)


def render_template(name: str, *, email: str, link: str) -> str:
    """Fills %EMAIL% / %LINK% with HTML-escaped values."""
    raw = (_TEMPLATE_DIR / name).read_text(encoding="utf-8")
    return raw.replace("%LINK%", html.escape(link, quote=True)).replace("%EMAIL%", html.escape(email))
