# 轻遇（Qingyu）V2

> 遇见同频的你

「轻遇」是一款干净、温暖、低噪音的中文优先社交应用。V2 在 V1 Android 离线演示 MVP 之上，新增 **Python FastAPI 联机后端**，安卓端支持 **联机模式 + WebSocket 实时聊天**，同时保留 **本地演示模式零门槛可用**。

技术栈：

- **Android**：Kotlin · Jetpack Compose · Material 3 · Room · DataStore · Retrofit / OkHttp WebSocket
- **Backend**：Python 3.12 · FastAPI · SQLAlchemy Async · Pydantic v2 · JWT ·（可选）PostgreSQL + pgvector · Redis

## 功能概览

1. **引导与 AI 对话画像**  
   本地昵称即可开始；3–5 轮自然语言对话生成可编辑「同频名片」。本地模式可配置 OpenAI 兼容 LLM（引导对话 + 名片抽取 + 聊天回复，失败回退本地引擎）；联机模式由后端代理 LLM / 启发式抽取。

2. **今日推荐**  
   每日一批 3–5 张精选推荐；划完展示「今日推荐已看完」，不会自动无限加载。手动刷新优先选择今日尚未展示过的候选人。

3. **聊天**  
   互相「想认识」后进入 1 对 1 会话；置顶共同破冰话题；本地演示模拟回复，联机模式经 REST + WebSocket 实时收发（断线自动重连）。

4. **联机模式**  
   「我的 → 联机模式」可开关、配置后端地址（模拟器默认 `http://10.0.2.2:8000`）、注册 / 登录；JWT 与模式状态持久化到 DataStore。

5. **安全**  
   拉黑 / 举报后立即从推荐与会话列表屏蔽。

## 项目结构

```
app/                 # Android 客户端（V1 离线 + V2 联机）
backend/             # FastAPI 联机后端
docker-compose.yml   # postgres(pgvector) + redis + backend
design/              # 应用图标源文件
```

## 后端：本地启动

零外部依赖（SQLite Async + 内存缓存 / PubSub）：

```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

- 健康检查：`GET http://localhost:8000/health`
- API 文档：`http://localhost:8000/docs`
- 前缀：`/api/v1`

### docker-compose 一键启动

```bash
# 仓库根目录
docker compose up --build
```

服务：

| 服务 | 说明 |
|------|------|
| `postgres` | `pgvector/pgvector:pg16` |
| `redis` | Redis 7 |
| `backend` | FastAPI，宿主机 `8000` |

### 主要环境变量

复制 `backend/.env.example` 按需修改：

| 变量 | 说明 |
|------|------|
| `APP_ENV` | `local` / `docker` / `production` |
| `DATABASE_URL` | 默认 SQLite；Docker 用 `postgresql+asyncpg://...` |
| `REDIS_URL` | 非本地模式使用，如 `redis://redis:6379/0` |
| `JWT_SECRET` | 生产必填；本地留空则自动生成并落盘 |
| `LLM_BASE_URL` / `LLM_API_KEY` / `LLM_MODEL` | OpenAI 兼容接口；无 Key 时走中文启发式 |
| `ONBOARDING_TURNS` | 3–5，默认 4 |
| `DAILY_MATCH_LIMIT` | 3–5，默认 5 |
| `SEED_DEMO_USERS` / `DEMO_AUTO_LIKE` | 中文种子用户与单向 like，便于首次互配 |

### 后端测试

```bash
cd backend
pip install -r requirements.txt
pytest -q
```

## 安卓端

### 环境要求

- JDK 17+
- Android SDK（compileSdk 35）
- 建议真机或模拟器 Android 8.0+（minSdk 26）

### 构建与测试

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew testDebugUnitTest
./gradlew assembleDebug

# APK：app/build/outputs/apk/debug/app-debug.apk
```

### 联机模式配置

1. 先启动后端（本机 `8000` 端口）。
2. 打开 App → **我的** → **联机模式 / 账号登录**。
3. 开启联机开关；模拟器后端地址默认 `http://10.0.2.2:8000`，真机改为电脑局域网 IP（如 `http://192.168.x.x:8000`）。
4. 注册或登录后即可使用服务端每日推荐与 WebSocket 聊天。

不配置联机时，**默认仍为本地演示模式**，可完全离线使用。

### 可选：本地 LLM

**我的 → 配置 AI 接口**：填写 Base URL / API Key / Model 后，离线模式下的引导对话、名片抽取与聊天回复都会优先走该接口，失败自动回退本地引擎。仓库内从不硬编码密钥。

## V2 体验修复（相对 V1）

1. **导航重置**：画像加载后固定 `startDestination`，避免引导完成或「重新 AI 对话」时跳过「同频名片」确认页。
2. **离线 LLM 覆盖**：配置 API 后，引导对话与名片抽取也接入该 API。
3. **每日一批**：划完展示「今日推荐已看完」；手动刷新优先未展示候选人。
4. **自适应图标**：前景波纹缩放到约 66/108 安全区，珊瑚→杏色渐变置于背景层。

## License

MIT（示例 MVP）
