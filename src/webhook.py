"""Secure receiver for Meta WhatsApp Cloud API webhook events."""

from __future__ import annotations

import hashlib
import hmac
import json
import logging
import os
import re
from pathlib import Path
from typing import Any

from dotenv import load_dotenv
from flask import Flask, Response, jsonify, request

PROJECT_ROOT = Path(__file__).resolve().parent.parent
# Read only the project's .env and preserve variables already supplied by the
# process (for example, GitHub Actions secrets).
load_dotenv(PROJECT_ROOT / ".env", override=False)

LOGGER = logging.getLogger("autoremind.webhook")
MAX_REQUEST_BYTES = 1024 * 1024
_SIGNATURE_RE = re.compile(r"^sha256=([0-9a-f]{64})$")
_SAFE_CODE_RE = re.compile(r"^\d{1,12}$")
_STATUSES = {"sent", "delivered", "read", "failed"}


def create_app(
    *, app_secret: str | None = None, verify_token: str | None = None
) -> Flask:
    """Create the webhook app, failing closed if either secret is unavailable."""
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    LOGGER.setLevel(logging.INFO)
    secret = app_secret if app_secret is not None else os.getenv("META_APP_SECRET", "")
    # HMAC keys are the exact configured UTF-8 bytes. Do not silently trim or
    # otherwise normalize a secret; whitespace in the configured value matters.
    token = (verify_token if verify_token is not None else os.getenv("WEBHOOK_VERIFY_TOKEN", "")).strip()
    if not secret or not secret.strip() or not token:
        raise RuntimeError("META_APP_SECRET and WEBHOOK_VERIFY_TOKEN are required")

    app = Flask(__name__)
    app.config["MAX_CONTENT_LENGTH"] = MAX_REQUEST_BYTES
    app.config["META_APP_SECRET"] = secret
    app.config["WEBHOOK_VERIFY_TOKEN"] = token

    @app.before_request
    def reject_oversized_declared_body() -> Response | None:
        # Flask's default 413 response does not include query data. This check
        # also avoids parsing a declared oversized request body.
        if request.content_length is not None and request.content_length > MAX_REQUEST_BYTES:
            return jsonify(error="request too large"), 413
        return None

    @app.after_request
    def log_response_status(response: Response) -> Response:
        # Never include request.url: verification GET URLs contain the token.
        if request.path in {"/webhook", "/health"}:
            LOGGER.info("HTTP response method=%s path=%s status=%d", request.method, request.path, response.status_code)
        return response

    @app.get("/health")
    def health() -> Response:
        return jsonify(status="ok")

    @app.get("/webhook")
    def verify() -> Response | tuple[Response, int]:
        mode = request.args.get("hub.mode")
        received_token = request.args.get("hub.verify_token")
        challenge = request.args.get("hub.challenge")
        if not mode or not received_token or not challenge:
            return jsonify(error="missing verification parameters"), 400
        if mode != "subscribe" or not hmac.compare_digest(received_token, token):
            return jsonify(error="verification failed"), 403
        return Response(challenge, status=200, content_type="text/plain; charset=utf-8")

    @app.post("/webhook")
    def receive() -> tuple[Response, int] | Response:
        LOGGER.info("Incoming webhook POST path=/webhook content_length=%s", request.content_length if request.content_length is not None else "unknown")
        raw_body = request.get_data(cache=True, as_text=False)
        signature_header = request.headers.get("X-Hub-Signature-256")
        if signature_header is None:
            LOGGER.warning("Webhook signature diagnostic code=SIGNATURE_HEADER_MISSING")
            return jsonify(error="invalid signature"), 401
        match = _SIGNATURE_RE.fullmatch(signature_header)
        if match is None:
            LOGGER.warning("Webhook signature diagnostic code=SIGNATURE_FORMAT_INVALID")
            return jsonify(error="invalid signature"), 401
        # Sign exactly the bytes Flask received, before any decoding or JSON parsing.
        expected = hmac.new(secret.encode("utf-8"), raw_body, hashlib.sha256).hexdigest()
        if not hmac.compare_digest(match.group(1), expected):
            LOGGER.warning("Webhook signature diagnostic code=SIGNATURE_DIGEST_MISMATCH")
            return jsonify(error="invalid signature"), 401
        LOGGER.info("Webhook signature diagnostic code=SIGNATURE_VALID")

        try:
            payload = json.loads(raw_body)
        except (json.JSONDecodeError, UnicodeDecodeError):
            return jsonify(error="malformed payload"), 400
        if not isinstance(payload, dict):
            return jsonify(error="malformed payload"), 400
        if payload.get("object") != "whatsapp_business_account":
            # Signed events for other products/types are acknowledged safely.
            return jsonify(status="ignored"), 200

        event_types: set[str] = set()
        for entry in _as_list(payload.get("entry")):
            if not isinstance(entry, dict):
                continue
            for change in _as_list(entry.get("changes")):
                if not isinstance(change, dict):
                    continue
                value = change.get("value")
                if not isinstance(value, dict):
                    continue
                if _as_list(value.get("statuses")):
                    event_types.add("statuses")
                if _as_list(value.get("messages")):
                    event_types.add("messages")
                for status in _as_list(value.get("statuses")):
                    if not isinstance(status, dict):
                        continue
                    name = status.get("status")
                    if not isinstance(name, str) or name not in _STATUSES:
                        LOGGER.info("Ignored WhatsApp status event.")
                        continue
                    error_codes = _diagnostic_codes(status.get("errors")) if name == "failed" else []
                    if error_codes:
                        LOGGER.warning("WhatsApp delivery status=%s diagnostic_codes=%s", name, ",".join(error_codes))
                    else:
                        LOGGER.info("WhatsApp delivery status=%s", name)
        for event_type in sorted(event_types):
            LOGGER.info("WhatsApp webhook event_type=%s", event_type)
        if not event_types:
            LOGGER.info("WhatsApp webhook event_type=other")
        return jsonify(status="received"), 200

    return app


def _as_list(value: Any) -> list[Any]:
    return value if isinstance(value, list) else []


def _diagnostic_codes(errors: Any) -> list[str]:
    """Extract only bounded numeric codes; omit all provider text/details."""
    codes: list[str] = []
    for error in _as_list(errors):
        if not isinstance(error, dict):
            continue
        code = error.get("code")
        if isinstance(code, int) and not isinstance(code, bool):
            candidate = str(code)
        elif isinstance(code, str):
            candidate = code
        else:
            continue
        if _SAFE_CODE_RE.fullmatch(candidate) and candidate not in codes:
            codes.append(candidate)
    return codes


def main() -> None:
    """Run the local receiver; configure the public tunnel separately."""
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    # Werkzeug's default access log includes the URL and query string, which
    # would disclose hub.verify_token during Meta's GET verification.
    logging.getLogger("werkzeug").disabled = True
    app = create_app()
    app.run(host="127.0.0.1", port=5000, debug=False, use_reloader=False)


if __name__ == "__main__":
    main()
