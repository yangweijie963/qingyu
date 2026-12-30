# 轻遇 Qingyu V4 后端

FastAPI + SQLAlchemy Async + Pydantic v2 + Alembic + Pillow。接口前缀 `/api/v1`，交互文档在 `/docs`。

探针：`GET /healthz`（存活）、`GET /readyz`（数据库就绪）、`GET /health`（详情）。版本号 `4.0.0`。

## 本地运行（零依赖）

```bash
cd backend
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

默认 `APP_ENV=local`：SQLite（`./data/qingyu.db`）+ 内存缓存/PubSub。短信 `SMS_PROVIDER=console` 时验证码打印到控制台，并在响应中返回 `dev_code`。

## Docker 运行

在仓库根目录：

```bash
docker compose up --build
```

启动 PostgreSQL 16 + pgvector、Redis 7 和后端（8000 端口）。可用环境变量覆盖：

```bash
JWT_SECRET=... LLM_API_KEY=... docker compose up --build
```

## 测试

```bash
cd backend && pip install -r requirements.txt && pytest -q
```

## 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/auth/register` | 用户名或手机号 + 密码注册 |
| POST | `/auth/login` | 登录，返回 JWT |
| POST | `/auth/sms/send` | 发送短信验证码（V4） |
| POST | `/auth/sms/login` | 验证码登录 / 自动建号（V4） |
| GET | `/auth/me` | 当前用户 |
| DELETE | `/account` | 注销账号（软删 + 清理会话/媒体，V4） |
| GET/PUT | `/profile` | 同频名片与筛选条件（PUT 支持部分更新；含 `photos`） |
| POST | `/profile/avatar` | multipart 头像上传（JPEG/PNG/WebP → 512² WebP） |
| POST | `/profile/photos` | 上传生活照（最多 4 张，V4） |
| DELETE | `/profile/photos/{id}` | 删除生活照（V4） |
| POST | `/onboarding/chat` | AI 引导对话，完成后生成画像与偏好向量 |
| GET | `/matches/daily` | 每日 3–5 个推荐，`?refresh=true` 换一批（含 `photos`） |
| POST | `/matches/{target_user_id}/action` | `like` / `skip`，互相喜欢时创建会话 |
| GET | `/conversations` | 会话列表（含 `unread_count`、预览、`peer_avatar_url`） |
| GET/POST | `/conversations/{id}/messages` | 消息记录 / 发送文本消息（`message_type=text`） |
| POST | `/conversations/{id}/images` | 聊天发图 multipart（V4） |
| POST | `/conversations/{id}/read` | 标记已读 |
| POST | `/safety/block` | 拉黑 |
| POST | `/safety/report` | 举报（默认同时拉黑） |
| WS | `/ws/chat?token=<jwt>` | 实时聊天（也可用 `/api/v1/ws/chat`） |
| GET | `/uploads/avatars|chat|photos/...` | 静态媒体 |

ID 以字符串返回，时间为毫秒时间戳。错误统一为 `{"detail": "中文说明", "code": "..."}`。

### 引导对话

- 服务端记录模式：先发 `{}` 获取开场问题，之后每次发 `{"message": "..."}`，达到 `ONBOARDING_TURNS` 轮自动完成；满 3 轮可发 `{"finish": true}` 提前完成。
- 客户端记录模式（Android）：发 `{"nickname": "...", "messages": [{"role": "user", "content": "..."}], "finished": false}`，`finished=true` 时生成画像。

### WebSocket

客户端发送 `{"type": "message", "conversation_id": "1", "content": "你好", "client_msg_id": "可选"}` 或 `{"type": "ping"}`。
服务端返回 `connected`、`ack`、`new_message`（含 `message_type` / `image_url`）、`new_match`、`blocked`、`pong`、`error`。

## 配置

完整列表见 `.env.example`。

- `JWT_SECRET`：未设置时自动生成随机密钥并保存到 `.jwt_secret`（本地在 SQLite 同目录，Docker 在 `backend_data` 卷）。`APP_ENV=production` 时必须显式设置。
- `LLM_BASE_URL` / `LLM_API_KEY` / `LLM_MODEL`：OpenAI 兼容接口。未配置或调用失败时使用离线中文启发式。
- `SMS_PROVIDER`：`console` / `aliyun` / `tencent`。
- `SENSITIVE_WORDS` / `SENSITIVE_WORDS_FILE`：扩展敏感词库（覆盖昵称、简介、聊天文本）。
- `RATE_LIMIT_*`：认证 / 短信 / 匹配限流；单测可设 `RATE_LIMIT_ENABLED=false`。
- 匹配：年龄与性别为硬筛选；`same_city_preferred` 让 `filter_city`（为空时用所在城市）的用户优先。偏好向量为 64 维，PostgreSQL 存为 pgvector，SQLite 存为 JSON。
- 演示数据：启动时幂等写入 20 位演示用户。`DEMO_AUTO_LIKE=true` 时部分演示用户会预先喜欢新注册用户，`DEMO_AUTO_REPLY=true` 时演示用户会自动回复。
