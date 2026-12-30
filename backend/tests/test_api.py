from __future__ import annotations

import json

import httpx
from fastapi.testclient import TestClient

from app.db import VECTOR_DIM
from app.main import create_app
from app.services.llm import LLMClient
from tests.conftest import API, make_settings, mutual_pair, onboard, register


def test_health_and_cors(client):
    body = client.get("/health").json()
    assert body["status"] == "ok" and body["database"] == "sqlite" and body["cache"] == "memory"
    assert body["llm"] == "heuristic"
    assert body["version"].startswith("4.")
    healthz = client.get("/healthz").json()
    assert healthz["status"] == "ok" and healthz["version"] == body["version"]
    readyz = client.get("/readyz").json()
    assert readyz["status"] == "ready" and readyz["database"] == "sqlite"
    response = client.options(
        f"{API}/auth/login",
        headers={"Origin": "http://10.0.2.2:8000", "Access-Control-Request-Method": "POST"},
    )
    assert response.headers["access-control-allow-origin"] == "*"
    assert client.get("/nope").json()["detail"] == "接口不存在"


def test_auth_flow(client):
    r = client.post(f"{API}/auth/register", json={"phone": "13800138000", "password": "secret123", "nickname": "小青"})
    assert r.status_code == 201
    assert r.json()["user"]["nickname"] == "小青"
    assert "password_hash" not in r.text

    dup = client.post(f"{API}/auth/register", json={"phone": "13800138000", "password": "secret123"})
    assert dup.status_code == 409 and dup.json()["detail"] == "该手机号已注册"

    login = client.post(f"{API}/auth/login", json={"account": "13800138000", "password": "secret123"})
    assert login.status_code == 200
    token = login.json()["access_token"]
    me = client.get(f"{API}/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert me.json()["phone"] == "13800138000"

    bad = client.post(f"{API}/auth/login", json={"phone": "13800138000", "password": "wrongpass"})
    assert bad.status_code == 401 and bad.json()["detail"] == "账号或密码错误"
    assert client.get(f"{API}/auth/me").json()["detail"] == "请先登录"
    assert client.get(f"{API}/auth/me", headers={"Authorization": "Bearer abc"}).status_code == 401
    demo = client.post(f"{API}/auth/login", json={"username": "demo_p01", "password": "secret123"})
    assert demo.status_code == 401


def test_validation_messages_are_chinese(client):
    r = client.post(f"{API}/auth/register", json={"username": "bob", "password": "1"})
    assert r.status_code == 422 and r.json()["detail"] == "密码至少需要 6 个字符"
    r = client.post(f"{API}/auth/register", json={"password": "secret123"})
    assert r.json()["detail"] == "请填写手机号或用户名"
    r = client.post(f"{API}/auth/register", json={"phone": "abc", "password": "secret123"})
    assert r.json()["detail"] == "手机号格式不正确"


def test_profile_update(make_user):
    user = make_user()
    initial = user.get("/profile").json()
    assert initial["onboarding_completed"] is False
    r = user.put(
        "/profile",
        {
            "nickname": "阿青", "city": "上海", "age": 27, "gender": "男", "bio": "你好",
            "interests": ["徒步", "摄影"], "tags": "户外,摄影", "communication_style": "直球",
            "values": ["真诚"], "looking_for": "户外搭子",
            "filters": {"city": "上海", "same_city_preferred": False, "age_min": 20, "age_max": 35,
                        "gender_preference": "female"},
        },
    )
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["gender"] == "male" and body["tags"] == ["户外", "摄影"]
    assert body["filter_city"] == "上海" and body["filters"]["city"] == "上海"
    assert body["same_city_preferred"] is False and body["gender_preference"] == "female"
    assert "徒步" in body["preference_summary"]
    assert len(body["embedding"]) == VECTOR_DIM and body["embedding"] != initial["embedding"]

    partial = user.put("/profile", {"bio": "更新"}).json()
    assert partial["nickname"] == "阿青" and partial["bio"] == "更新"
    assert user.put("/profile", {"age_min": 40, "age_max": 30}).status_code == 400
    assert user.put("/profile", {"gender_preference": "robot"}).status_code == 400
    assert user.put("/profile", {"age": 12}).status_code == 422


def test_onboarding_offline(make_user):
    user = make_user()
    start = user.post("/onboarding/chat").json()
    assert start["turn"] == 0 and start["source"] == "heuristic" and "轻遇" in start["reply"]
    assert user.post("/onboarding/chat", {}).json()["reply"] == start["reply"]

    first = user.post("/onboarding/chat", {"message": "最近迷上了读书和咖啡"}).json()
    assert first["turn"] == 1 and not first["completed"] and "咖啡" in first["reply"]
    assert user.post("/onboarding/chat", {"finish": True}).status_code == 400
    user.post("/onboarding/chat", {"message": "我慢热"})
    third = user.post("/onboarding/chat", {"message": "想找可以深度交流的朋友"}).json()
    assert third["can_finish"] and not third["completed"]
    done = user.post("/onboarding/chat", {"message": "我在杭州，26岁，女生"}).json()
    assert done["completed"] and done["turn"] == 4
    persona = done["persona"]
    assert persona["city"] == "杭州" and persona["age"] == 26 and persona["gender"] == "female"
    assert {"读书", "咖啡"} <= set(persona["interests"])
    assert "慢热" in persona["communication_style"]
    assert persona["onboarding_completed"]
    assert len(done["embedding"]) == VECTOR_DIM
    assert user.get("/auth/me").json()["onboarding_completed"] is True

    restart = user.post("/onboarding/chat", {"reset": True}).json()
    assert restart["turn"] == 0 and len(restart["turns"]) == 1


def test_onboarding_early_finish(make_user):
    user = make_user()
    for answer in ["喜欢跑步", "幽默一点"]:
        user.post("/onboarding/chat", {"message": answer})
    done = user.post("/onboarding/chat", {"message": "运动伙伴", "finish": True}).json()
    assert done["completed"] and done["turn"] == 3


def test_daily_matches_and_cache(make_user):
    user = make_user()
    onboard(user)
    first = user.get("/matches/daily").json()
    assert first["cached"] is False
    assert 3 <= len(first["items"]) <= 5
    card = first["items"][0]
    assert card["match_reason"] and card["icebreaker"]
    assert card["city"] == "杭州"
    assert "phone" not in card

    second = user.get("/matches/daily").json()
    assert second["cached"] is True
    assert [c["target_user_id"] for c in second["items"]] == [c["target_user_id"] for c in first["items"]]
    assert len(user.get("/matches/daily", params={"limit": 3}).json()["items"]) == 3

    refreshed = user.get("/matches/daily", params={"refresh": True}).json()
    assert refreshed["batch"] == 1
    old = {c["target_user_id"] for c in first["items"]}
    assert not old & {c["target_user_id"] for c in refreshed["items"]}

    user.put("/profile", {"gender_preference": "male", "age_min": 25, "age_max": 32})
    filtered = user.get("/matches/daily").json()
    assert filtered["cached"] is False and filtered["items"]
    for c in filtered["items"]:
        assert c["gender"] == "male" and 25 <= c["age"] <= 32


def test_matches_survive_cache_loss(client, app, make_user):
    user = make_user()
    first = user.get("/matches/daily").json()
    app.state.container.cache._store.clear()
    again = user.get("/matches/daily").json()
    assert again["cached"] is True
    assert again["items"][0]["icebreaker"] == first["items"][0]["icebreaker"]


def test_first_time_user_can_mutual_match(make_user):
    user = make_user()
    onboard(user)
    matches = user.get("/matches/daily").json()["items"]
    results = [user.post(f"/matches/{m['target_user_id']}/action", {"action": "like"}).json() for m in matches]
    mutual = [r for r in results if r["mutual_match"]]
    assert mutual
    conv = mutual[0]["conversation"]
    card = next(m for m in matches if m["target_user_id"] == mutual[0]["target_user_id"])
    assert conv["icebreaker"] == card["icebreaker"]
    conversations = user.get("/conversations").json()
    assert len(conversations) == len(mutual)


def test_demo_like_guaranteed_for_narrow_filters(make_user):
    user = make_user()
    user.put("/profile", {"gender_preference": "male", "age_min": 33, "age_max": 33})
    matches = user.get("/matches/daily").json()["items"]
    assert len(matches) == 1
    result = user.post(f"/matches/{matches[0]['target_user_id']}/action", {"action": "like"}).json()
    assert result["mutual_match"] is True


def test_skip_and_repeat_actions(make_user):
    user = make_user()
    target = user.get("/matches/daily").json()["items"][0]["target_user_id"]
    r = user.post(f"/matches/{target}/action", {"action": "skip"}).json()
    assert r["mutual_match"] is False and r["conversation_id"] is None
    assert user.post(f"/matches/{target}/action", {"action": "skip"}).status_code == 200
    assert user.post(f"/matches/{target}/action", {"action": "like"}).status_code == 409
    assert target not in [m["target_user_id"] for m in user.get("/matches/daily").json()["items"]]
    assert user.post(f"/matches/{user.id}/action", {"action": "like"}).status_code == 400
    assert user.post("/matches/99999/action", {"action": "like"}).status_code == 404
    assert user.post(f"/matches/{target}/action", {"action": "hug"}).status_code == 422


def test_chat_rest(make_user):
    a, b, outsider = make_user(), make_user(), make_user()
    cid = mutual_pair(a, b)
    again = b.post(f"/matches/{a.id}/action", {"action": "like"}).json()
    assert again["conversation_id"] == cid

    m1 = a.post(f"/conversations/{cid}/messages", {"content": "你好", "client_msg_id": "c1"})
    assert m1.status_code == 201
    dup = a.post(f"/conversations/{cid}/messages", {"content": "你好", "client_msg_id": "c1"})
    assert dup.json()["id"] == m1.json()["id"]
    m2 = b.post(f"/conversations/{cid}/messages", {"content": "嗨"}).json()
    m3 = a.post(f"/conversations/{cid}/messages", {"content": "最近好吗"}).json()

    history = b.get(f"/conversations/{cid}/messages").json()
    assert [m["content"] for m in history["items"]] == ["你好", "嗨", "最近好吗"]
    page = a.get(f"/conversations/{cid}/messages", params={"limit": 2}).json()
    assert page["has_more"] and [m["id"] for m in page["items"]] == [m2["id"], m3["id"]]
    older = a.get(f"/conversations/{cid}/messages", params={"before_id": m2["id"]}).json()
    assert [m["id"] for m in older["items"]] == [m1.json()["id"]]
    newer = a.get(f"/conversations/{cid}/messages", params={"after_id": m2["id"]}).json()
    assert [m["id"] for m in newer["items"]] == [m3["id"]]

    conv = b.get("/conversations").json()[0]
    assert conv["peer_id"] == a.id and conv["last_message"]["content"] == "最近好吗"

    assert outsider.get(f"/conversations/{cid}/messages").status_code == 404
    assert outsider.post(f"/conversations/{cid}/messages", {"content": "x"}).status_code == 404
    assert a.post(f"/conversations/{cid}/messages", {"content": "   "}).status_code == 422


def test_block_excludes_everywhere(make_user):
    a, b = make_user(), make_user()
    onboard(b)
    cid = mutual_pair(a, b)
    target = a.get("/matches/daily").json()["items"][0]["target_user_id"]

    assert a.post("/safety/block", {"target_user_id": target}).json()["blocked"] is True
    assert target not in [m["target_user_id"] for m in a.get("/matches/daily").json()["items"]]
    assert target not in [m["target_user_id"] for m in a.get("/matches/daily", params={"refresh": True}).json()["items"]]
    assert a.post(f"/matches/{target}/action", {"action": "like"}).status_code == 403

    a.post("/safety/block", {"target_user_id": b.id})
    assert a.post("/safety/block", {"target_user_id": b.id}).status_code == 200
    assert a.get("/conversations").json() == []
    assert b.get("/conversations").json() == []
    assert b.post(f"/conversations/{cid}/messages", {"content": "在吗"}).status_code == 403
    assert a.post("/safety/block", {"target_user_id": a.id}).status_code == 400


def test_report(make_user):
    a, b, c = make_user(), make_user(), make_user()
    cid = mutual_pair(a, b)
    r = a.post("/safety/report", {"target_user_id": b.id, "reason": "骚扰", "detail": "言语不当", "conversation_id": cid})
    assert r.status_code == 201
    assert r.json()["status"] == "pending" and r.json()["blocked"] is True
    assert a.get("/conversations").json() == []

    r2 = a.post("/safety/report", {"target_user_id": c.id, "reason": "广告", "block": False})
    assert r2.json()["blocked"] is False
    assert a.post(f"/matches/{c.id}/action", {"action": "like"}).status_code == 200
    bad = a.post("/safety/report", {"target_user_id": c.id, "reason": "x", "conversation_id": cid})
    assert bad.status_code == 404


def test_demo_auto_reply(tmp_path):
    with TestClient(create_app(make_settings(tmp_path, demo_auto_reply=True))) as client:
        user = register(client)
        cid = None
        for m in user.get("/matches/daily").json()["items"]:
            r = user.post(f"/matches/{m['target_user_id']}/action", {"action": "like"}).json()
            if r["mutual_match"]:
                cid = r["conversation_id"]
                break
        user.post(f"/conversations/{cid}/messages", {"content": "你好"})
        messages = user.get(f"/conversations/{cid}/messages").json()["items"]
        assert len(messages) == 2 and messages[1]["sender_id"] != user.id


def test_llm_backed_onboarding_and_matches(tmp_path):
    settings = make_settings(tmp_path, llm_api_key="k", llm_base_url="https://llm.test/v1", onboarding_turns=3)

    def handler(request: httpx.Request):
        body = json.loads(request.content)
        system = body["messages"][0]["content"]
        if "画像分析" in system:
            content = json.dumps({"city": "深圳", "age": 30, "gender": "male", "interests": ["编程", "吉他"],
                                  "communication_style": "直球", "looking_for": "学习伙伴", "values": ["持续成长"],
                                  "bio": "工程师", "preference_summary": "深圳工程师"}, ensure_ascii=False)
        elif "推荐文案" in system:
            payload = json.loads(body["messages"][1]["content"])
            content = json.dumps([{"id": c["id"], "match_reason": "LLM理由", "icebreaker": "LLM破冰"}
                                  for c in payload["candidates"]], ensure_ascii=False)
        else:
            content = "LLM提问？"
        return httpx.Response(200, json={"choices": [{"message": {"content": content}}]})

    app = create_app(settings)
    with TestClient(app) as client:
        app.state.container.llm = LLMClient(settings, transport=httpx.MockTransport(handler))
        user = register(client)
        start = user.post("/onboarding/chat", {}).json()
        assert start["reply"] == "LLM提问？" and start["source"] == "llm"
        for answer in ["a", "b", "c"]:
            result = user.post("/onboarding/chat", {"message": answer}).json()
        assert result["completed"] and result["source"] == "llm"
        assert result["persona"]["city"] == "深圳" and result["persona"]["interests"] == ["编程", "吉他"]
        matches = user.get("/matches/daily").json()["items"]
        assert all(m["match_reason"] == "LLM理由" and m["icebreaker"] == "LLM破冰" for m in matches)


def test_android_client_contract(client):
    r = client.post(f"{API}/auth/register", json={"username": "小明", "password": "secret123", "nickname": "小明"})
    token = r.json()
    assert isinstance(token["user_id"], str) and token["username"] == "小明"
    h = {"Authorization": f"Bearer {token['access_token']}"}

    assert isinstance(client.get(f"{API}/auth/me", headers=h).json()["id"], str)
    profile = client.get(f"{API}/profile", headers=h).json()
    dto_keys = ["nickname", "age", "gender", "city", "bio", "interests", "tags", "communication_style",
                "looking_for", "onboarding_completed", "filter_city", "same_city_preferred", "age_min",
                "age_max", "gender_preference"]
    dto = {k: profile[k] for k in dto_keys}
    dto.update(gender="不限", gender_preference="不限")
    saved = client.put(f"{API}/profile", headers=h, json=dto)
    assert saved.status_code == 200 and saved.json()["gender"] == "other"

    turns: list[dict] = []
    for answer in ["喜欢徒步", "幽默", "户外搭子", "成都 28岁 男"]:
        reply = client.post(f"{API}/onboarding/chat", headers=h,
                            json={"nickname": "小明", "messages": turns, "finished": False}).json()
        assert reply["assistant_message"] and reply["done"] is False
        turns += [{"role": "assistant", "content": reply["assistant_message"]}, {"role": "user", "content": answer}]
    done = client.post(f"{API}/onboarding/chat", headers=h,
                       json={"nickname": "小明", "messages": turns, "finished": True}).json()
    assert done["done"] is True and done["persona"]["city"] == "成都"

    daily = client.get(f"{API}/matches/daily", headers=h, params={"refresh": True}).json()
    assert daily["exhausted"] is False and daily["batch"] == 0
    match = None
    for item in daily["items"]:
        assert isinstance(item["user_id"], str)
        res = client.post(f"{API}/matches/{item['user_id']}/action", headers=h, json={"action": "like"}).json()
        if res["mutual_match"]:
            match = res
            break
    assert match and match["icebreaker"] and match["peer"]["user_id"] == item["user_id"]
    cid = match["conversation_id"]
    msg = client.post(f"{API}/conversations/{cid}/messages", headers=h, json={"content": "你好"}).json()
    assert isinstance(msg["created_at"], int) and msg["sender_is_me"] is True
    convs = client.get(f"{API}/conversations", headers=h).json()
    assert convs[0]["peer_nickname"] == item["nickname"] and convs[0]["last_message_preview"] == "你好"
    history = client.get(f"{API}/conversations/{cid}/messages", headers=h).json()
    assert history["icebreaker"] == match["icebreaker"] and history["items"][0]["id"] == msg["id"]
    report = client.post(f"{API}/safety/report", headers=h, json={"target_user_id": item["user_id"], "reason": "用户举报"})
    assert report.status_code == 201
