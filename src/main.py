"""Command line entry point for the AutoRemind WhatsApp reminder."""

from __future__ import annotations

import argparse
import json
import logging
import os
import re
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Any
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from dotenv import load_dotenv

from src.daily_state import GitHubDailyState, StateError
from src.whatsapp import WhatsAppClient, WhatsAppError

ROOT = Path(__file__).resolve().parent.parent
CONFIG_PATH = ROOT / "config.json"
LOGGER = logging.getLogger("autoremind")
_PHONE_RE = re.compile(r"^\+?[1-9]\d{7,14}$")


class ConfigurationError(ValueError):
    """Raised when local configuration is invalid or incomplete."""


@dataclass(frozen=True)
class Settings:
    enabled: bool
    live_send_enabled: bool
    consent: bool
    message: str
    hour: int
    minute: int
    timezone: str
    recipient: str
    phone_number_id: str
    access_token: str
    api_version: str
    template_name: str
    template_language: str


def _boolean(value: Any, name: str) -> bool:
    if isinstance(value, bool):
        return value
    raise ConfigurationError(f"{name} must be true or false")


def load_settings(config_path: Path = CONFIG_PATH, *, load_env: bool = True) -> Settings:
    """Load JSON plus environment secrets and validate values."""
    if load_env:
        load_dotenv(ROOT / ".env", override=False)
    try:
        config = json.loads(config_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise ConfigurationError("Could not read valid config.json") from exc
    if not isinstance(config, dict):
        raise ConfigurationError("Configuration root must be a JSON object")

    schedule = config.get("schedule")
    if not isinstance(schedule, dict):
        raise ConfigurationError("schedule must be an object")
    try:
        hour, minute = int(schedule["hour"]), int(schedule["minute"])
    except (KeyError, TypeError, ValueError) as exc:
        raise ConfigurationError("schedule.hour and schedule.minute must be integers") from exc
    if not (0 <= hour <= 23 and 0 <= minute <= 59):
        raise ConfigurationError("schedule time is outside the valid 24-hour range")
    timezone = schedule.get("timezone")
    if not isinstance(timezone, str) or not timezone.strip():
        raise ConfigurationError("schedule.timezone is required")
    try:
        ZoneInfo(timezone)
    except ZoneInfoNotFoundError as exc:
        raise ConfigurationError("schedule.timezone must be a recognized IANA timezone") from exc
    message = config.get("message")
    if not isinstance(message, str) or not message.strip():
        raise ConfigurationError("message must be a non-empty string")

    env = os.environ
    recipient = env.get("WHATSAPP_RECIPIENT_NUMBER", "").strip()
    if recipient and not _PHONE_RE.fullmatch(recipient):
        raise ConfigurationError("WHATSAPP_RECIPIENT_NUMBER must use international digits, optionally prefixed by +")
    consent_text = env.get("RECIPIENT_CONSENT", "false").strip().lower()
    live_text = env.get("LIVE_SEND_ENABLED", "false").strip().lower()
    if consent_text not in {"true", "false"}:
        raise ConfigurationError("RECIPIENT_CONSENT must be true or false")
    if live_text not in {"true", "false"}:
        raise ConfigurationError("LIVE_SEND_ENABLED must be true or false")
    template_name = env.get("WHATSAPP_TEMPLATE_NAME", "").strip()
    template_language = env.get("WHATSAPP_TEMPLATE_LANGUAGE", "en_US").strip()
    if template_name and not re.fullmatch(r"[a-z0-9_]+", template_name):
        raise ConfigurationError("WHATSAPP_TEMPLATE_NAME must contain lowercase letters, digits, and underscores")
    if not re.fullmatch(r"[A-Za-z]{2,3}(?:_[A-Za-z0-9]{2,8})*", template_language):
        raise ConfigurationError("WHATSAPP_TEMPLATE_LANGUAGE has an invalid format")
    version = env.get("WHATSAPP_API_VERSION", "").strip()
    if version and not re.fullmatch(r"v\d+\.\d+", version):
        raise ConfigurationError("WHATSAPP_API_VERSION must look like vNN.N")
    return Settings(
        enabled=_boolean(config.get("enabled"), "enabled"),
        live_send_enabled=live_text == "true",
        consent=consent_text == "true",
        message=message.strip(), hour=hour, minute=minute, timezone=timezone.strip(),
        recipient=recipient,
        phone_number_id=env.get("WHATSAPP_PHONE_NUMBER_ID", "").strip(),
        access_token=env.get("WHATSAPP_ACCESS_TOKEN", "").strip(),
        api_version=version,
        template_name=template_name,
        template_language=template_language,
    )


def _set_enabled(config_path: Path, enabled: bool) -> None:
    try:
        config = json.loads(config_path.read_text(encoding="utf-8"))
        if not isinstance(config, dict):
            raise ValueError
        config["enabled"] = enabled
        config_path.write_text(json.dumps(config, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    except (OSError, json.JSONDecodeError, ValueError) as exc:
        raise ConfigurationError("Could not update the automation enabled setting") from exc


def run(*, dry_run: bool = False, config_path: Path = CONFIG_PATH) -> int:
    """Execute one reminder request; return a process-style status code."""
    try:
        settings = load_settings(config_path)
        if not settings.enabled:
            LOGGER.info("Automation is disabled; no request was made.")
            return 0
        if not settings.consent:
            LOGGER.info("Recipient consent is not confirmed; no request was made.")
            return 0
        if dry_run:
            LOGGER.info("Dry run: reminder is configured for %02d:%02d %s; no request was made.", settings.hour, settings.minute, settings.timezone)
            return 0
        if not settings.live_send_enabled:
            LOGGER.info("Live sending is disabled; no request was made.")
            return 0
        required = {
            "WHATSAPP_ACCESS_TOKEN": settings.access_token,
            "WHATSAPP_PHONE_NUMBER_ID": settings.phone_number_id,
            "WHATSAPP_RECIPIENT_NUMBER": settings.recipient,
            "WHATSAPP_TEMPLATE_NAME": settings.template_name,
            "WHATSAPP_API_VERSION": settings.api_version,
            "GITHUB_TOKEN": os.environ.get("GITHUB_TOKEN", "").strip(),
            "GITHUB_REPOSITORY": os.environ.get("GITHUB_REPOSITORY", "").strip(),
        }
        missing = [name for name, value in required.items() if not value]
        if missing:
            raise ConfigurationError("Missing required environment variables: " + ", ".join(missing))
        client = WhatsAppClient(settings.access_token, settings.phone_number_id, settings.api_version)
        state = GitHubDailyState(
            os.environ.get("GITHUB_TOKEN", "").strip(),
            os.environ.get("GITHUB_REPOSITORY", "").strip(),
        )
        try:
            if not state.reserve(settings.recipient, settings.timezone):
                LOGGER.info("A reminder attempt is already reserved for the recipient today.")
                return 0
        except StateError as exc:
            LOGGER.error("Persistent daily state unavailable; no message was sent: %s", exc)
            return 1
        LOGGER.info("Submitting configured reminder template request.")
        result = client.send_template(settings.recipient, settings.template_name, settings.template_language, settings.message)
        # A successful API response acknowledges acceptance only; WhatsApp delivery
        # status must be tracked separately via webhook/status events.
        message_ids = result.get("messages", [])
        LOGGER.info("WhatsApp API accepted the request (message identifiers: %d).", len(message_ids))
        return 0
    except ConfigurationError as exc:
        LOGGER.error("Configuration error: %s", exc)
        return 2
    except WhatsAppError as exc:
        LOGGER.error("WhatsApp request failed: %s", exc)
        return 1
    except StateError as exc:
        LOGGER.error("Persistent daily state unavailable; no message was sent: %s", exc)
        return 1


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Run or control the AutoRemind automation.")
    controls = parser.add_mutually_exclusive_group()
    controls.add_argument("--enable", action="store_true", help="Persistently enable automation in config.json")
    controls.add_argument("--disable", action="store_true", help="Persistently disable automation in config.json")
    parser.add_argument("--dry-run", action="store_true", help="Validate configuration without calling WhatsApp")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    if args.enable or args.disable:
        try:
            _set_enabled(CONFIG_PATH, args.enable)
            LOGGER.info("Automation %s.", "enabled" if args.enable else "disabled")
            return 0
        except ConfigurationError as exc:
            LOGGER.error("%s", exc)
            return 2
    return run(dry_run=args.dry_run)


if __name__ == "__main__":
    sys.exit(main())
