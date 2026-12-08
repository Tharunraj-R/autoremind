from unittest.mock import Mock

import requests

from src.daily_state import GitHubDailyState, StateError


def reply(status):
    response = Mock()
    response.status_code = status
    return response


def test_reserves_slot_with_create_only_contents_request(monkeypatch):
    get = Mock(return_value=reply(404))
    put = Mock(return_value=reply(201))
    monkeypatch.setattr("src.daily_state.requests.get", get)
    monkeypatch.setattr("src.daily_state.requests.put", put)
    state = GitHubDailyState("github-test-token", "owner/repo")

    assert state.reserve("14155550123", "Asia/Kolkata") is True
    assert ".autoremind-state/" in get.call_args.args[0]
    payload = put.call_args.kwargs["json"]
    assert "sha" not in payload
    assert put.call_args.kwargs["headers"]["Authorization"] == "Bearer github-test-token"


def test_existing_daily_slot_is_not_overwritten(monkeypatch):
    get = Mock(return_value=reply(200))
    put = Mock()
    monkeypatch.setattr("src.daily_state.requests.get", get)
    monkeypatch.setattr("src.daily_state.requests.put", put)

    assert GitHubDailyState("token", "owner/repo").reserve("14155550123", "Asia/Kolkata") is False
    put.assert_not_called()


def test_create_conflict_is_treated_as_already_reserved(monkeypatch):
    monkeypatch.setattr("src.daily_state.requests.get", Mock(return_value=reply(404)))
    monkeypatch.setattr("src.daily_state.requests.put", Mock(return_value=reply(409)))

    assert GitHubDailyState("token", "owner/repo").reserve("14155550123", "Asia/Kolkata") is False


def test_state_read_failure_fails_closed(monkeypatch):
    monkeypatch.setattr("src.daily_state.requests.get", Mock(side_effect=requests.Timeout))
    state = GitHubDailyState("token", "owner/repo")

    try:
        state.reserve("14155550123", "Asia/Kolkata")
    except StateError as exc:
        assert "unavailable" in str(exc)
    else:
        raise AssertionError("state timeout did not fail closed")


def test_state_write_failure_fails_closed(monkeypatch):
    monkeypatch.setattr("src.daily_state.requests.get", Mock(return_value=reply(404)))
    monkeypatch.setattr("src.daily_state.requests.put", Mock(return_value=reply(403)))
    state = GitHubDailyState("token", "owner/repo")

    try:
        state.reserve("14155550123", "Asia/Kolkata")
    except StateError as exc:
        assert "reserve" in str(exc)
    else:
        raise AssertionError("state permission failure did not fail closed")
