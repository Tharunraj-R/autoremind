"""Minimal client for Meta's official WhatsApp Cloud API."""

from __future__ import annotations

import logging
import re
from typing import Any

import requests

LOGGER = logging.getLogger("autoremind.whatsapp")
DEFAULT_TIMEOUT_SECONDS = 15


class WhatsAppError(RuntimeError):
    """Safe-to-log WhatsApp API error; never contains credentials or response bodies."""


class WhatsAppClient:
    """Send approved template messages without retries."""

    def __init__(self, access_token: str, phone_number_id: str, api_version: str, *, timeout: int = DEFAULT_TIMEOUT_SECONDS) -> None:
        if not access_token or not phone_number_id:
            raise WhatsAppError("Access token and phone number ID are required")
        if not re.fullmatch(r"v\d+\.\d+", api_version):
            raise WhatsAppError("WhatsApp API version is invalid")
        if not re.fullmatch(r"\d+", phone_number_id):
            raise WhatsAppError("WhatsApp phone number ID is invalid")
        if timeout <= 0:
            raise ValueError("timeout must be positive")
        self._access_token = access_token
        self._url = f"https://graph.facebook.com/{api_version}/{phone_number_id}/messages"
        self._timeout = timeout

    def send_template(self, recipient: str, template_name: str, language: str, message: str | None = None) -> dict[str, Any]:
        """Submit a template message. The API response does not prove delivery."""
        if not re.fullmatch(r"\+?[1-9]\d{7,14}", recipient):
            raise WhatsAppError("Recipient number is invalid")
        if not re.fullmatch(r"[a-z0-9_]+", template_name):
            raise WhatsAppError("Approved template name is invalid")
        if not re.fullmatch(r"[A-Za-z]{2,3}(?:_[A-Za-z0-9]{2,8})*", language):
            raise WhatsAppError("Template language is invalid")
        template: dict[str, Any] = {"name": template_name, "language": {"code": language}}
        if message is not None:
            template["components"] = [{"type": "body", "parameters": [{"type": "text", "text": message}]}]
        payload = {
            "messaging_product": "whatsapp",
            "recipient_type": "individual",
            "to": recipient.lstrip("+"),
            "type": "template",
            "template": template,
        }
        try:
            response = requests.post(
                self._url,
                headers={"Authorization": f"Bearer {self._access_token}", "Content-Type": "application/json"},
                json=payload,
                timeout=self._timeout,
            )
        except requests.Timeout as exc:
            LOGGER.warning("WhatsApp request timed out; its outcome may be unknown and was not retried.")
            raise WhatsAppError("Request timed out; outcome is unknown and no retry was attempted") from exc
        except requests.RequestException as exc:
            LOGGER.warning("WhatsApp transport failed; request was not retried.")
            raise WhatsAppError("Request transport failed; no retry was attempted") from exc
        if not 200 <= response.status_code < 300:
            LOGGER.warning("WhatsApp API returned HTTP %d.", response.status_code)
            raise WhatsAppError(f"WhatsApp API returned HTTP {response.status_code}")
        try:
            body = response.json()
        except (ValueError, requests.exceptions.JSONDecodeError) as exc:
            raise WhatsAppError("WhatsApp API returned invalid JSON") from exc
        if not isinstance(body, dict) or not isinstance(body.get("messages"), list):
            raise WhatsAppError("WhatsApp API response did not contain an accepted message")
        if not body["messages"] or any(not isinstance(item, dict) or not item.get("id") for item in body["messages"]):
            raise WhatsAppError("WhatsApp API response contained no valid message identifier")
        return body
