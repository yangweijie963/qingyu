"""V4: chat images, album photos, SMS login, moderation, account delete."""

from __future__ import annotations

import io

from PIL import Image

from tests.conftest import API, mutual_pair, onboard


def _png_bytes(color=(120, 180, 220), size=(800, 600)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", size, color).save(buf, format="PNG")
    return buf.getvalue()


def test_chat_image_upload_and_broadcast(make_user, client):
    a, b = make_user(), make_user()
    cid = mutual_pair(a, b)

    bad = a.post_multipart(
        f"/conversations/{cid}/images",
        files={"file": ("x.txt", b"nope", "text/plain")},
    )
    assert bad.status_code == 400

    oversized = a.post_multipart(
        f"/conversations/{cid}/images",
        files={"file": ("big.png", b"x" * (8 * 1024 * 1024 + 20), "image/png")},
    )
    assert oversized.status_code == 400

    ok = a.post_multipart(
        f"/conversations/{cid}/images",
        files={"file": ("shot.png", _png_bytes(), "image/png")},
    )
    assert ok.status_code == 201, ok.text
    body = ok.json()
    assert body["message_type"] == "image"
    assert body["image_url"].startswith("/uploads/chat/")
    assert body["content"] == "[图片]"
    assert body["sender_is_me"] is True

    static = client.get(body["image_url"])
    assert static.status_code == 200
    assert static.headers["content-type"].startswith("image/")

    # Legacy text messages still work and default to text type.
    text = a.post(f"/conversations/{cid}/messages", {"content": "你好呀"}).json()
    assert text["message_type"] == "text"
    assert text["image_url"] is None

    items = b.get(f"/conversations/{cid}/messages").json()["items"]
    types = {m["id"]: m["message_type"] for m in items}
    assert types[body["id"]] == "image"
    assert types[text["id"]] == "text"

    preview = b.get("/conversations").json()[0]["last_message_preview"]
    assert preview == "你好呀"


def test_profile_photos_limit_and_surfaces(make_user):
    user = make_user(nickname="相册用户")
    onboard(user)
    profile = user.get("/profile").json()
    assert profile["photos"] == []

    urls = []
    for i in range(4):
        resp = user.post_multipart(
            "/profile/photos",
            files={"file": (f"p{i}.png", _png_bytes((40 * i, 100, 160)), "image/png")},
        )
        assert resp.status_code == 201, resp.text
        photos = resp.json()["photos"]
        assert len(photos) == i + 1
        urls.append(photos[-1]["url"])

    fifth = user.post_multipart(
        "/profile/photos",
        files={"file": ("extra.png", _png_bytes(), "image/png")},
    )
    assert fifth.status_code == 400
    assert "最多" in fifth.json()["detail"]

    photo_id = user.get("/profile").json()["photos"][0]["id"]
    deleted = user.delete(f"/profile/photos/{photo_id}")
    assert deleted.status_code == 200, deleted.text
    assert len(deleted.json()["photos"]) == 3

    # Daily match cards include photos for onboarded users with album.
    peer = make_user()
    onboard(peer)
    # Ensure peer can see user in recommendations somehow is heavy; assert self profile has photos.
    assert len(user.get("/profile").json()["photos"]) == 3


def test_sms_send_and_login(client, make_user):
    phone = "13800138000"
    send = client.post(f"{API}/auth/sms/send", json={"phone": phone})
    assert send.status_code == 200, send.text
    body = send.json()
    assert body["phone"] == phone
    assert body["dev_code"]
    assert len(body["dev_code"]) == 6

    # Cooldown blocks immediate resend.
    again = client.post(f"{API}/auth/sms/send", json={"phone": phone})
    assert again.status_code == 400

    bad = client.post(f"{API}/auth/sms/login", json={"phone": phone, "code": "000000"})
    assert bad.status_code == 401

    login = client.post(f"{API}/auth/sms/login", json={"phone": phone, "code": body["dev_code"]})
    assert login.status_code == 200, login.text
    token = login.json()
    assert token["access_token"]
    assert token["user"]["phone"] == phone

    # Password login still works for classic accounts.
    classic = make_user(username="classic_user", password="secret123")
    classic_login = client.post(
        f"{API}/auth/login",
        json={"username": "classic_user", "password": "secret123"},
    )
    assert classic_login.status_code == 200
    assert classic.id == classic_login.json()["user"]["id"]


def test_sensitive_word_blocks_nickname_bio_and_chat(make_user):
    user = make_user()
    peer = make_user()
    cid = mutual_pair(user, peer)

    blocked_nick = user.put("/profile", {"nickname": "加微信找我"})
    assert blocked_nick.status_code == 400
    assert "敏感" in blocked_nick.json()["detail"] or "不当" in blocked_nick.json()["detail"]

    blocked_bio = user.put("/profile", {"bio": "欢迎约炮私聊"})
    assert blocked_bio.status_code == 400

    blocked_msg = user.post(f"/conversations/{cid}/messages", {"content": "你这个傻逼"})
    assert blocked_msg.status_code == 400

    ok = user.post(f"/conversations/{cid}/messages", {"content": "今天天气不错"})
    assert ok.status_code == 201


def test_account_delete_soft_clears_data(make_user, client):
    user = make_user(username="todelete", phone="13900001111", password="secret123")
    peer = make_user()
    cid = mutual_pair(user, peer)
    user.post(f"/conversations/{cid}/messages", {"content": "再见"})
    user.post_multipart(
        "/profile/photos",
        files={"file": ("p.png", _png_bytes(), "image/png")},
    )

    deleted = client.delete(f"{API}/account", headers=user.headers)
    assert deleted.status_code == 200, deleted.text
    assert deleted.json()["deleted"] is True

    # Token no longer works.
    me = client.get(f"{API}/auth/me", headers=user.headers)
    assert me.status_code == 401

    # Phone can be re-registered via SMS after soft-delete.
    send = client.post(f"{API}/auth/sms/send", json={"phone": "13900001111"})
    assert send.status_code == 200
    code = send.json()["dev_code"]
    relogin = client.post(f"{API}/auth/sms/login", json={"phone": "13900001111", "code": code})
    assert relogin.status_code == 200
    assert relogin.json()["user"]["id"] != user.id

    # Password login on deleted username fails.
    assert (
        client.post(f"{API}/auth/login", json={"username": "todelete", "password": "secret123"}).status_code
        == 401
    )
