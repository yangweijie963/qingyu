"""V3: avatar upload, unread / read receipts, health probes."""

from __future__ import annotations

import io

from PIL import Image

from tests.conftest import mutual_pair


def _png_bytes(color=(240, 120, 90), size=(640, 480)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", size, color).save(buf, format="PNG")
    return buf.getvalue()


def test_healthz_readyz(client):
    assert client.get("/healthz").json()["status"] == "ok"
    body = client.get("/readyz").json()
    assert body["status"] == "ready"
    assert body["database"] == "sqlite"


def test_avatar_upload_and_surfaces(make_user, client):
    user = make_user(nickname="有头像")
    profile = user.get("/profile").json()
    assert profile["avatar_url"] is None

    bad = user.post_multipart(
        "/profile/avatar",
        files={"file": ("notes.txt", b"not-an-image", "text/plain")},
    )
    assert bad.status_code == 400

    oversized = user.post_multipart(
        "/profile/avatar",
        files={"file": ("big.png", b"x" * (5 * 1024 * 1024 + 10), "image/png")},
    )
    assert oversized.status_code == 400

    ok = user.post_multipart(
        "/profile/avatar",
        files={"file": ("me.png", _png_bytes(), "image/png")},
    )
    assert ok.status_code == 200, ok.text
    body = ok.json()
    assert body["avatar_url"] == f"/uploads/avatars/{user.id}.webp"
    assert user.get("/profile").json()["avatar_url"] == body["avatar_url"]

    auth_me = client.get("/api/v1/auth/me", headers=user.headers).json()
    assert auth_me["avatar_url"] == body["avatar_url"]

    static = client.get(body["avatar_url"])
    assert static.status_code == 200
    assert static.headers["content-type"].startswith("image/")

    peer = make_user()
    # Peer should see avatar on daily cards after onboarding both sides is heavy;
    # verify conversation peer avatar instead after mutual like.
    cid = mutual_pair(user, peer)
    peer_view = peer.get("/conversations").json()[0]
    assert peer_view["peer_avatar_url"] == body["avatar_url"]
    assert peer_view["peer"]["avatar_url"] == body["avatar_url"]
    assert peer_view["unread_count"] == 0


def test_unread_count_and_mark_read(make_user):
    a, b = make_user(), make_user()
    cid = mutual_pair(a, b)

    a.post(f"/conversations/{cid}/messages", {"content": "第一句"})
    a.post(f"/conversations/{cid}/messages", {"content": "第二句"})

    b_list = b.get("/conversations").json()
    assert len(b_list) == 1
    assert b_list[0]["unread_count"] == 2
    assert b_list[0]["last_message_preview"] == "第二句"

    a_list = a.get("/conversations").json()
    assert a_list[0]["unread_count"] == 0  # own messages do not count

    marked = b.post(f"/conversations/{cid}/read", {}).json()
    assert marked["unread_count"] == 0
    assert marked["last_read_msg_id"] > 0
    assert b.get("/conversations").json()[0]["unread_count"] == 0

    a.post(f"/conversations/{cid}/messages", {"content": "第三句"})
    assert b.get("/conversations").json()[0]["unread_count"] == 1

    mid = a.post(f"/conversations/{cid}/messages", {"content": "第四句"}).json()["id"]
    assert b.get("/conversations").json()[0]["unread_count"] == 2
    partial = b.post(f"/conversations/{cid}/read", {"message_id": int(mid) - 1}).json()
    assert partial["unread_count"] == 1
    full = b.post(f"/conversations/{cid}/read", {}).json()
    assert full["unread_count"] == 0
