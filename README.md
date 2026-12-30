# 轻遇（Qingyu）V3

> 遇见同频的你

「轻遇」是一款干净、温暖、低噪音的中文优先社交应用。V3 在 V2 联机后端 + 安卓双模式之上，补齐 **头像上传展示、未读/已读、本地通知**，并提供 **GitHub Actions CI/CD** 与 **生产 HTTPS 部署模板**。

技术栈：

- **Android**：Kotlin · Jetpack Compose · Material 3 · Room · DataStore · Retrofit / OkHttp WebSocket · Coil
- **Backend**：Python 3.12 · FastAPI · SQLAlchemy Async · Alembic · Pillow · JWT ·（可选）PostgreSQL + pgvector · Redis

## 功能概览

1. **引导与 AI 对话画像** — 本地昵称即可开始；3–5 轮对话生成可编辑「同频名片」。
2. **今日推荐** — 每日一批 3–5 张；划完展示「今日推荐已看完」。
3. **头像（V3）** — 相册选图上传；联机存服务端 `/uploads/avatars/`，离线存本地；无图时暖色首字头像。
4. **聊天与未读（V3）** — 互相「想认识」后 1 对 1 会话；会话列表与底部「聊天」Tab 显示未读角标；进入会话自动已读。
5. **本地通知（V3）** — 联机模式下新匹配 / 非当前会话新消息可弹出系统通知（可在「我的」开关，兼容 Android 13+ 权限）。
6. **联机模式** — 「我的 → 联机模式」配置后端地址、注册 / 登录；JWT 持久化。
7. **安全** — 拉黑 / 举报后立即屏蔽。

## 项目结构

```
app/                   # Android 客户端（本地 + 联机）
backend/               # FastAPI 联机后端 + Alembic
deploy/                # 生产 docker-compose + Caddy HTTPS
.github/workflows/     # CI：pytest + Android 构建 / Release
design/                # 应用图标源文件
DEPLOY.md              # 生产部署五分钟上手
```

## 后端：本地启动

```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

- 存活：`GET /healthz` · 就绪：`GET /readyz` · 详情：`GET /health`
- API 文档：`http://localhost:8000/docs` · 前缀：`/api/v1`
- 头像：`POST /api/v1/profile/avatar` · 静态：`/uploads/avatars/...`
- 已读：`POST /api/v1/conversations/{id}/read`

### docker-compose 一键启动

```bash
docker compose up --build
```

### 后端测试

```bash
cd backend && pip install -r requirements.txt && pytest -q
```

## 安卓端

版本：**3.0.0**（`versionCode` 3）

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew testDebugUnitTest
./gradlew assembleDebug
# APK：app/build/outputs/apk/debug/app-debug.apk
```

联机模式：模拟器默认 `http://10.0.2.2:8000`；真机填局域网 IP 或生产 HTTPS 域名（见 [DEPLOY.md](DEPLOY.md)）。

## 生产部署

见 **[DEPLOY.md](DEPLOY.md)**：`deploy/docker-compose.prod.yml` + Caddy 自动 HTTPS，约 5 分钟拉起。

## CI/CD

推送或 PR 到 `main` 时运行 `backend-test` 与 `android-build`（上传 `qingyu-debug.apk` Artifact）。推送 `v*` 标签时创建 GitHub Release 并附带 APK。

## License

MIT（示例 MVP）
