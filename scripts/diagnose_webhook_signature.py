"""Send synthetic signed requests to the local receiver without contacting Meta."""

from __future__ import annotations

import hashlib
import hmac
import os
import sys

import requests
from dotenv import load_dotenv

from src.webhook import PROJECT_ROOT


def main() -> int:
    load_dotenv(PROJECT_ROOT / ".env", override=False)
    secret = os.getenv("META_APP_SECRET", "")
    if not secret or not secret.strip():
        print("Blocked: META_APP_SECRET is not configured.")
        return 2

    url = "http://127.0.0.1:5000/webhook"
    body = b'{"object":"whatsapp_business_account","entry":[]}'
    digest = hmac.new(secret.encode("utf-8"), body, hashlib.sha256).hexdigest()
    cases = (
        ("valid synthetic signature", {"X-Hub-Signature-256": f"sha256={digest}"}, 200),
        ("missing signature", {}, 401),
        ("malformed signature", {"X-Hub-Signature-256": "sha256=invalid"}, 401),
        ("mismatched signature", {"X-Hub-Signature-256": "sha256=" + "0" * 64}, 401),
    )
    failed = False
    for label, headers, expected in cases:
        try:
            response = requests.post(url, data=body, headers=headers, timeout=5)
        except requests.RequestException:
            print("Could not reach the local receiver at 127.0.0.1:5000.")
            return 3
        passed = response.status_code == expected
        print(f"{label}: {'PASS' if passed else 'FAIL'} (HTTP {response.status_code}; expected {expected})")
        failed |= not passed
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
