from __future__ import annotations

import itertools

import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app

API = "/api/v1"


def make_settings(tmp_path, **overrides) -> Settings:
    values = dict(
        app_env="local",
        database_url=f"sqlite+aiosqlite:///{tmp_path / 'test.db'}",
        redis_url="",
        jwt_secret="test-secret-for-qingyu-tests-0123456789",
        bcrypt_rounds=4,
        llm_api_key="",
        seed_demo_users=True,
        demo_auto_like=True,
        demo_auto_reply=False,
        onboarding_turns=4,
        daily_match_limit=5,
        upload_dir=str(tmp_path / "uploads"),
    )
    values.update(overrides)
    return Settings(_env_file=None, **values)


@pytest.fixture
def settings(tmp_path) -> Settings:
    return make_settings(tmp_path)


@pytest.fixture
def app(settings):
    return create_app(settings)


@pytest.fixture
def client(app):
    with TestClient(app) as c:
        yield c


class Account:
    def __init__(self, client: TestClient, payload: dict):
        self.client = client
        self.token = payload["access_token"]
        self.id = payload["user"]["id"]
        self.user = payload["user"]
        self.headers = {"Authorization": f"Bearer {self.token}"}

    def get(self, path, **kw):
        return self.client.get(API + path, headers=self.headers, **kw)

    def post(self, path, json=None, **kw):
        return self.client.post(API + path, headers=self.headers, json=json, **kw)

    def put(self, path, json=None, **kw):
        return self.client.put(API + path, headers=self.headers, json=json, **kw)

    def delete(self, path, **kw):
        return self.client.delete(API + path, headers=self.headers, **kw)

    def post_multipart(self, path, files=None, data=None, **kw):
        return self.client.post(API + path, headers=self.headers, files=files, data=data, **kw)

    def ws(self, path="/ws/chat"):
        return self.client.websocket_connect(f"{path}?token={self.token}")


_counter = itertools.count(1)


def register(client: TestClient, **kw) -> Account:
    body = {"username": f"user{next(_counter)}", "password": "secret123"}
    body.update(kw)
    response = client.post(f"{API}/auth/register", json=body)
    assert response.status_code == 201, response.text
    return Account(client, response.json())


@pytest.fixture
def make_user(client):
    return lambda **kw: register(client, **kw)


ONBOARDING_ANSWERS = [
    "最近迷上了读书和咖啡，周末也会看独立电影",
    "我慢热，喜欢深度聊天",
    "想找可以深度交流的朋友",
    "我在杭州，26岁，女生",
]


def onboard(account: Account, answers=ONBOARDING_ANSWERS) -> dict:
    assert account.post("/onboarding/chat", {}).status_code == 200
    result = {}
    for answer in answers:
        response = account.post("/onboarding/chat", {"message": answer})
        assert response.status_code == 200, response.text
        result = response.json()
    return result


def mutual_pair(a: Account, b: Account) -> int:
    assert a.post(f"/matches/{b.id}/action", {"action": "like"}).json()["mutual_match"] is False
    result = b.post(f"/matches/{a.id}/action", {"action": "like"}).json()
    assert result["mutual_match"] is True
    return result["conversation_id"]
