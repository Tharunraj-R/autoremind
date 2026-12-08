from unittest.mock import Mock

import pytest
import requests

from src.whatsapp import WhatsAppClient, WhatsAppError


@pytest.fixture
def client() -> WhatsAppClient:
    return WhatsAppClient("secret-test-token", "123456789", "v23.0")


def response(status: int, body: object) -> Mock:
    result = Mock()
    result.status_code = status
    result.json.return_value = body
    return result


def test_successful_template_request_is_validated_and_uses_https(client, monkeypatch):
    post = Mock(return_value=response(200, {"messages": [{"id": "wamid.test"}]}))
    monkeypatch.setattr("src.whatsapp.requests.post", post)
    result = client.send_template("+14155550123", "daily_reminder", "en_US", "A reminder")
    assert result["messages"][0]["id"] == "wamid.test"
    args, kwargs = post.call_args
    assert args[0].startswith("https://graph.facebook.com/v23.0/")
    assert kwargs["json"]["type"] == "template"
    assert kwargs["json"]["template"]["components"][0]["parameters"][0]["text"] == "A reminder"
    assert kwargs["json"]["to"] == "14155550123"
    assert kwargs["timeout"] > 0
    assert kwargs["headers"]["Authorization"] == "Bearer secret-test-token"


@pytest.mark.parametrize("status", [400, 401, 429, 500])
def test_api_http_failures_are_safe(client, monkeypatch, status):
    monkeypatch.setattr("src.whatsapp.requests.post", Mock(return_value=response(status, {"error": "private response"})))
    with pytest.raises(WhatsAppError, match=f"HTTP {status}") as exc:
        client.send_template("14155550123", "daily_reminder", "en_US")
    assert "private response" not in str(exc.value)
    assert "secret-test-token" not in str(exc.value)


def test_timeout_is_not_retried(client, monkeypatch):
    post = Mock(side_effect=requests.Timeout)
    monkeypatch.setattr("src.whatsapp.requests.post", post)
    with pytest.raises(WhatsAppError, match="no retry"):
        client.send_template("14155550123", "daily_reminder", "en_US")
    post.assert_called_once()


def test_invalid_success_response_fails(client, monkeypatch):
    monkeypatch.setattr("src.whatsapp.requests.post", Mock(return_value=response(200, {"messages": []})))
    with pytest.raises(WhatsAppError, match="identifier"):
        client.send_template("14155550123", "daily_reminder", "en_US")


def test_missing_credentials_rejected():
    with pytest.raises(WhatsAppError):
        WhatsAppClient("", "123", "v23.0")


def test_invalid_recipient_rejected_before_request(client, monkeypatch):
    post = Mock()
    monkeypatch.setattr("src.whatsapp.requests.post", post)
    with pytest.raises(WhatsAppError, match="Recipient"):
        client.send_template("not-a-number", "daily_reminder", "en_US")
    post.assert_not_called()
