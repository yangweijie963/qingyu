from __future__ import annotations

import pytest
from fastapi.testclient import TestClient
from starlette.websockets import WebSocketDisconnect

from app.main import create_app
from tests.conftest import make_settings, mutual_pair, register


def test_ws_rejects_bad_token(client):
    with client.websocket_connect("/ws/chat?token=bad") as ws:
        event = ws.receive_json()
        assert event["type"] == "error" and event["code"] == "invalid_token"
        with pytest.raises(WebSocketDisconnect) as exc:
            ws.receive_json()
        assert exc.value.code == 4401
    with client.websocket_connect("/ws/chat") as ws:
        assert ws.receive_json()["code"] == "missing_token"


def test_ws_bidirectional_chat(make_user):
    a, b = make_user(), make_user()
    cid = mutual_pair(a, b)
    with a.ws() as wa, b.ws("/api/v1/ws/chat") as wb:
        assert wa.receive_json() == {"type": "connected", "user_id": a.id}
        assert wb.receive_json()["user_id"] == b.id

        wa.send_json({"type": "ping"})
        assert wa.receive_json() == {"type": "pong"}

        wa.send_json({"type": "message", "conversation_id": cid, "content": "你好呀", "client_msg_id": "w1"})
        ack = wa.receive_json()
        assert ack["type"] == "ack" and ack["client_msg_id"] == "w1"
        pushed = wb.receive_json()
        assert pushed["type"] == "new_message" and pushed["message"]["id"] == ack["message"]["id"]

        wb.send_json({"type": "message", "conversation_id": cid, "content": "嗨", "client_msg_id": "w2"})
        assert wb.receive_json()["type"] == "ack"
        assert wa.receive_json()["message"]["content"] == "嗨"

        # Retrying with the same client id is idempotent.
        wa.send_json({"type": "message", "conversation_id": cid, "content": "你好呀", "client_msg_id": "w1"})
        assert wa.receive_json()["message"]["id"] == ack["message"]["id"]

        # REST sends are pushed over the socket too.
        b.post(f"/conversations/{cid}/messages", {"content": "来自 REST"})
        assert wa.receive_json()["message"]["content"] == "来自 REST"
        assert wb.receive_json()["message"]["content"] == "来自 REST"

    history = a.get(f"/conversations/{cid}/messages").json()["items"]
    assert [m["content"] for m in history] == ["你好呀", "嗨", "来自 REST"]


def test_ws_errors_and_block(make_user):
    a, b, c = make_user(), make_user(), make_user()
    cid = mutual_pair(a, b)
    with c.ws() as wc:
        wc.receive_json()
        wc.send_text("not json")
        assert wc.receive_json()["code"] == "invalid_json"
        wc.send_json({"type": "dance"})
        assert wc.receive_json()["code"] == "unsupported_type"
        wc.send_json({"type": "message", "conversation_id": cid, "content": ""})
        assert wc.receive_json()["code"] == "invalid_message"
        wc.send_json({"type": "message", "conversation_id": cid, "content": "hi", "client_msg_id": "x"})
        err = wc.receive_json()
        assert err["code"] == "conversation_not_found" and err["client_msg_id"] == "x"

    with b.ws() as wb:
        wb.receive_json()
        a.post("/safety/block", {"target_user_id": b.id})
        assert wb.receive_json() == {"type": "blocked", "user_id": a.id}
        wb.send_json({"type": "message", "conversation_id": cid, "content": "在吗"})
        assert wb.receive_json()["code"] == "conversation_blocked"


def test_ws_match_notification(make_user):
    a, b = make_user(), make_user()
    a.post(f"/matches/{b.id}/action", {"action": "like"})
    with a.ws() as wa:
        wa.receive_json()
        b.post(f"/matches/{a.id}/action", {"action": "like"})
        event = wa.receive_json()
        assert event["type"] == "new_match" and event["conversation"]["peer_id"] == b.id


def test_ws_demo_reply_after_ack(tmp_path):
    with TestClient(create_app(make_settings(tmp_path, demo_auto_reply=True))) as client:
        user = register(client)
        cid = next(
            r["conversation_id"]
            for r in (
                user.post(f"/matches/{m['target_user_id']}/action", {"action": "like"}).json()
                for m in user.get("/matches/daily").json()["items"]
            )
            if r["mutual_match"]
        )
        with user.ws() as ws:
            ws.receive_json()
            ws.send_json({"type": "message", "conversation_id": cid, "content": "你好"})
            assert ws.receive_json()["type"] == "ack"
            reply = ws.receive_json()
            assert reply["type"] == "new_message" and reply["message"]["sender_id"] != user.id


def test_ws_android_envelope_and_rest_echo(make_user):
    a, b = make_user(), make_user()
    cid = mutual_pair(a, b)
    with a.ws() as wa, b.ws() as wb:
        wa.receive_json()
        wb.receive_json()
        wa.send_json({"type": "chat.message", "conversation_id": cid, "content": "双发"})
        ack = wa.receive_json()
        assert ack["ack"] is True and ack["conversation_id"] == cid
        rest = a.post(f"/conversations/{cid}/messages", {"content": "双发"}).json()
        assert rest["id"] == ack["message_id"]
        pushed = wb.receive_json()
        assert pushed["type"] == "new_message" and pushed["content"] == "双发"
        assert pushed["sender_id"] == a.id and isinstance(pushed["created_at"], int)
    assert len(a.get(f"/conversations/{cid}/messages").json()["items"]) == 1
