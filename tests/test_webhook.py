import hashlib
import hmac
import json
import logging

import pytest

from src.webhook import MAX_REQUEST_BYTES, create_app

SECRET = "test-app-secret"
VERIFY_TOKEN = "test-verify-token"


@pytest.fixture
def client():
    return create_app(app_secret=SECRET, verify_token=VERIFY_TOKEN).test_client()


def signed_headers(body: bytes) -> dict[str, str]:
    digest = hmac.new(SECRET.encode(), body, hashlib.sha256).hexdigest()
    return {"Content-Type": "application/json", "X-Hub-Signature-256": f"sha256={digest}"}


def event(*statuses):
    return {"object": "whatsapp_business_account", "entry": [{"changes": [{"value": {"statuses": list(statuses)}}]}]}


def status(name, **extra):
    return {"status": name, "id": "private-id", "recipient_id": "14155550123", **extra}


def test_verification_success(client):
    response = client.get("/webhook", query_string={"hub.mode": "subscribe", "hub.verify_token": VERIFY_TOKEN, "hub.challenge": "challenge-123"})
    assert response.status_code == 200
    assert response.get_data(as_text=True) == "challenge-123"


def test_invalid_verification_token(client):
    response = client.get("/webhook?hub.mode=subscribe&hub.verify_token=wrong&hub.challenge=123")
    assert response.status_code == 403


@pytest.mark.parametrize("query", ["", "?hub.mode=subscribe", "?hub.verify_token=x&hub.challenge=1"])
def test_missing_verification_parameters(client, query):
    assert client.get("/webhook" + query).status_code == 400


def test_missing_secrets_fail_safely(monkeypatch):
    monkeypatch.delenv("META_APP_SECRET", raising=False)
    monkeypatch.delenv("WEBHOOK_VERIFY_TOKEN", raising=False)
    with pytest.raises(RuntimeError, match="required"):
        create_app()


def test_valid_signature_accepts_all_delivery_statuses(client, caplog):
    body = json.dumps(event(*(status(value) for value in ("sent", "delivered", "read", "failed")))).encode()
    with caplog.at_level(logging.INFO, logger="autoremind.webhook"):
        response = client.post("/webhook", data=body, headers=signed_headers(body))
    assert response.status_code == 200
    assert "status=sent" in caplog.text and "status=delivered" in caplog.text
    assert "status=read" in caplog.text and "status=failed" in caplog.text
    assert "SIGNATURE_VALID" in caplog.text
    assert "event_type=statuses" in caplog.text
    assert "HTTP response method=POST path=/webhook status=200" in caplog.text


def test_invalid_signature_rejected(client):
    assert client.post("/webhook", data=b"{}", headers={"X-Hub-Signature-256": "sha256=" + "0" * 64}).status_code == 401


def test_invalid_signature_is_logged_safely(client, caplog):
    private = "PRIVATE_SIGNATURE_CONTENT"
    with caplog.at_level(logging.INFO, logger="autoremind.webhook"):
        response = client.post("/webhook", data=private.encode(), headers={"X-Hub-Signature-256": "sha256=" + "0" * 64})
    assert response.status_code == 401
    assert "SIGNATURE_DIGEST_MISMATCH" in caplog.text
    assert "status=401" in caplog.text
    assert private not in caplog.text


def test_standard_message_event_type_and_logs_omit_sensitive_data(client, caplog):
    private = "PRIVATE_MESSAGE_BODY"
    payload = {"object": "whatsapp_business_account", "entry": [{"id": "PRIVATE_ACCOUNT", "changes": [{"field": "messages", "value": {"messages": [{"from": "14155550123", "id": "PRIVATE_ID", "text": {"body": private}}]}}]}]}
    body = json.dumps(payload).encode()
    with caplog.at_level(logging.INFO, logger="autoremind.webhook"):
        response = client.post("/webhook", data=body, headers=signed_headers(body))
    assert response.status_code == 200
    assert "event_type=messages" in caplog.text
    assert "code=SIGNATURE_VALID" in caplog.text
    assert "14155550123" not in caplog.text
    assert "PRIVATE_ACCOUNT" not in caplog.text and "PRIVATE_ID" not in caplog.text
    assert private not in caplog.text


def test_missing_signature_rejected(client):
    response = client.post("/webhook", data=b"{}")
    assert response.status_code == 401


def test_missing_signature_has_safe_reason_code(client, caplog):
    with caplog.at_level(logging.WARNING, logger="autoremind.webhook"):
        response = client.post("/webhook", data=b"{}")
    assert response.status_code == 401
    assert "SIGNATURE_HEADER_MISSING" in caplog.text


@pytest.mark.parametrize("header", ["", "sha256=abc", "SHA256=" + "a" * 64, "sha256=" + "g" * 64])
def test_malformed_signature_has_safe_reason_code(client, caplog, header):
    with caplog.at_level(logging.WARNING, logger="autoremind.webhook"):
        response = client.post("/webhook", data=b"{}", headers={"X-Hub-Signature-256": header})
    assert response.status_code == 401
    assert "SIGNATURE_FORMAT_INVALID" in caplog.text


def test_malformed_payload_rejected_with_valid_signature(client):
    body = b"{bad json"
    response = client.post("/webhook", data=body, headers=signed_headers(body))
    assert response.status_code == 400


def test_oversized_payload_rejected(client):
    body = b"x" * (MAX_REQUEST_BYTES + 1)
    response = client.post("/webhook", data=body, headers=signed_headers(body))
    assert response.status_code == 413


def test_failed_diagnostic_logs_only_numeric_error_code(client, caplog):
    private_text = "PRIVATE_ERROR_TEXT_DO_NOT_LOG"
    payload = event(status("failed", errors=[{"code": 131047, "title": private_text, "message": private_text, "href": private_text}]))
    body = json.dumps(payload).encode()
    with caplog.at_level(logging.WARNING, logger="autoremind.webhook"):
        response = client.post("/webhook", data=body, headers=signed_headers(body))
    assert response.status_code == 200
    assert "131047" in caplog.text
    assert private_text not in caplog.text
    assert "14155550123" not in caplog.text and "private-id" not in caplog.text


def test_unexpected_signed_event_is_acknowledged(client):
    body = json.dumps({"object": "other"}).encode()
    response = client.post("/webhook", data=body, headers=signed_headers(body))
    assert response.status_code == 200
    assert response.json == {"status": "ignored"}


def test_health_response_is_minimal(client):
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json == {"status": "ok"}
    assert SECRET not in response.get_data(as_text=True)
    assert VERIFY_TOKEN not in response.get_data(as_text=True)
