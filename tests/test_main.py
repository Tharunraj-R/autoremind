import json

from src.main import ConfigurationError, load_settings, run


def config_file(tmp_path, **overrides):
    data = {
        "enabled": True,
        "schedule": {"hour": 9, "minute": 0, "timezone": "Asia/Kolkata"},
        "message": "A reminder",
    }
    data.update(overrides)
    path = tmp_path / "config.json"
    path.write_text(json.dumps(data), encoding="utf-8")
    return path


def clear_secrets(monkeypatch):
    for name in (
        "WHATSAPP_ACCESS_TOKEN", "WHATSAPP_PHONE_NUMBER_ID", "WHATSAPP_RECIPIENT_NUMBER",
        "WHATSAPP_API_VERSION", "WHATSAPP_TEMPLATE_NAME", "WHATSAPP_TEMPLATE_LANGUAGE",
        "RECIPIENT_CONSENT", "LIVE_SEND_ENABLED",
    ):
        monkeypatch.delenv(name, raising=False)


def test_config_validation_and_defaults(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    settings = load_settings(config_file(tmp_path), load_env=False)
    assert settings.hour == 9 and settings.minute == 0
    assert settings.timezone == "Asia/Kolkata"
    assert settings.live_send_enabled is False


def test_invalid_config_fails(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    path = config_file(tmp_path, schedule={"hour": 25, "minute": 0, "timezone": "Asia/Kolkata"})
    try:
        load_settings(path, load_env=False)
    except ConfigurationError as exc:
        assert "outside" in str(exc)
    else:
        raise AssertionError("invalid hour accepted")


def test_dry_run_does_not_require_credentials_or_call_api(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    monkeypatch.setenv("RECIPIENT_CONSENT", "true")
    monkeypatch.setattr("src.main.WhatsAppClient", lambda *args: (_ for _ in ()).throw(AssertionError("API client instantiated")))
    monkeypatch.setattr("src.main.GitHubDailyState", lambda *args: (_ for _ in ()).throw(AssertionError("daily slot consumed")))
    assert run(dry_run=True, config_path=config_file(tmp_path)) == 0


def test_disabled_automation_does_not_call_api(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    monkeypatch.setattr("src.main.WhatsAppClient", lambda *args: (_ for _ in ()).throw(AssertionError("API client instantiated")))
    assert run(config_path=config_file(tmp_path, enabled=False)) == 0


def test_missing_credentials_reported_when_live_gates_open(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    monkeypatch.setenv("RECIPIENT_CONSENT", "true")
    monkeypatch.setenv("LIVE_SEND_ENABLED", "true")
    assert run(config_path=config_file(tmp_path)) == 2


def test_consent_required_even_if_live_is_enabled(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    monkeypatch.setenv("LIVE_SEND_ENABLED", "true")
    assert run(config_path=config_file(tmp_path)) == 0


def test_live_send_disabled_by_default(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    monkeypatch.setenv("RECIPIENT_CONSENT", "true")
    assert run(config_path=config_file(tmp_path)) == 0


def test_recipient_format_validation(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    monkeypatch.setenv("WHATSAPP_RECIPIENT_NUMBER", "bad-number")
    try:
        load_settings(config_file(tmp_path), load_env=False)
    except ConfigurationError as exc:
        assert "international digits" in str(exc)
    else:
        raise AssertionError("invalid recipient accepted")


def test_consent_required_before_request(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    monkeypatch.setenv("LIVE_SEND_ENABLED", "true")
    monkeypatch.setenv("WHATSAPP_ACCESS_TOKEN", "token")
    monkeypatch.setenv("WHATSAPP_PHONE_NUMBER_ID", "123456789")
    monkeypatch.setenv("WHATSAPP_RECIPIENT_NUMBER", "14155550123")
    monkeypatch.setenv("WHATSAPP_TEMPLATE_NAME", "daily_reminder")
    monkeypatch.setattr("src.main.WhatsAppClient", lambda *args: (_ for _ in ()).throw(AssertionError("API client instantiated")))
    assert run(config_path=config_file(tmp_path)) == 0


def test_scheduled_then_manual_run_share_daily_slot(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    for key, value in {
        "RECIPIENT_CONSENT": "true", "LIVE_SEND_ENABLED": "true",
        "WHATSAPP_ACCESS_TOKEN": "test-token", "WHATSAPP_PHONE_NUMBER_ID": "123456789",
        "WHATSAPP_RECIPIENT_NUMBER": "14155550123", "WHATSAPP_TEMPLATE_NAME": "daily_reminder",
        "WHATSAPP_API_VERSION": "v23.0", "GITHUB_TOKEN": "github-test-token",
        "GITHUB_REPOSITORY": "owner/repo",
    }.items():
        monkeypatch.setenv(key, value)
    reservations = iter((True, False))
    api_calls = []

    class State:
        def __init__(self, *args):
            pass

        def reserve(self, *args):
            return next(reservations)

    class Client:
        def __init__(self, *args):
            pass

        def send_template(self, *args):
            api_calls.append(args)
            return {"messages": [{"id": "wamid.test"}]}

    monkeypatch.setattr("src.main.GitHubDailyState", State)
    monkeypatch.setattr("src.main.WhatsAppClient", Client)
    path = config_file(tmp_path)

    # Scheduled and workflow_dispatch entry points invoke the same guarded run.
    assert run(config_path=path) == 0
    assert run(config_path=path) == 0
    assert len(api_calls) == 1


def test_state_failure_prevents_api_request(tmp_path, monkeypatch):
    clear_secrets(monkeypatch)
    for key, value in {
        "RECIPIENT_CONSENT": "true", "LIVE_SEND_ENABLED": "true",
        "WHATSAPP_ACCESS_TOKEN": "test-token", "WHATSAPP_PHONE_NUMBER_ID": "123456789",
        "WHATSAPP_RECIPIENT_NUMBER": "14155550123", "WHATSAPP_TEMPLATE_NAME": "daily_reminder",
        "WHATSAPP_API_VERSION": "v23.0", "GITHUB_TOKEN": "github-test-token",
        "GITHUB_REPOSITORY": "owner/repo",
    }.items():
        monkeypatch.setenv(key, value)

    class State:
        def __init__(self, *args):
            pass

        def reserve(self, *args):
            raise __import__("src.daily_state", fromlist=["StateError"]).StateError("unavailable")

    monkeypatch.setattr("src.main.GitHubDailyState", State)
    monkeypatch.setattr("src.main.WhatsAppClient.send_template", lambda *args: (_ for _ in ()).throw(AssertionError("API called")))
    assert run(config_path=config_file(tmp_path)) == 1
