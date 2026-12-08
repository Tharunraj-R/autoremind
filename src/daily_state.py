"""GitHub Contents API backed, create-only daily send reservations."""

from __future__ import annotations

import base64
from datetime import datetime
import hashlib
import json
import logging
import re
from zoneinfo import ZoneInfo

import requests

LOGGER = logging.getLogger("autoremind.state")


class StateError(RuntimeError):
    """Persistent send state could not safely be read or reserved."""


class GitHubDailyState:
    """Reserve one attempt per local date and recipient using create-only files."""

    def __init__(self, token: str, repository: str, *, timeout: int = 15) -> None:
        if not token or not re.fullmatch(r"[^/]+/[^/]+", repository):
            raise StateError("GitHub persistent state configuration is missing or invalid")
        self._token = token
        self._url = f"https://api.github.com/repos/{repository}/contents/.autoremind-state"
        self._timeout = timeout

    def reserve(self, recipient: str, timezone: str, *, now: datetime | None = None) -> bool:
        """Return true for a new reservation, false if today's slot already exists."""
        try:
            local_now = (now or datetime.now(ZoneInfo(timezone))).astimezone(ZoneInfo(timezone))
            date = local_now.date().isoformat()
            recipient_hash = hashlib.sha256(recipient.encode("utf-8")).hexdigest()
            path = f"{date}-{recipient_hash}.json"
            headers = {
                "Authorization": f"Bearer {self._token}",
                "Accept": "application/vnd.github+json",
                "X-GitHub-Api-Version": "2022-11-28",
            }
            check = requests.get(f"{self._url}/{path}", headers=headers, timeout=self._timeout)
            if check.status_code == 200:
                return False
            if check.status_code != 404:
                raise StateError("Could not read GitHub daily send state")
            body = {
                "message": f"Reserve AutoRemind attempt for {date}",
                "content": base64.b64encode(
                    json.dumps({"date": date, "status": "reserved"}).encode("utf-8")
                ).decode("ascii"),
            }
            response = requests.put(f"{self._url}/{path}", headers=headers, json=body, timeout=self._timeout)
            if response.status_code in (200, 201):
                return True
            if response.status_code == 409:
                # A competing workflow created the same path after our GET.
                return False
            raise StateError("Could not reserve GitHub daily send state")
        except StateError:
            raise
        except (requests.RequestException, ValueError, KeyError) as exc:
            LOGGER.error("GitHub daily state operation failed; no message will be sent.")
            raise StateError("GitHub daily state is unavailable") from exc
