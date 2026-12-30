# 轻遇（Qingyu）V4

> 遇见同频的你

「轻遇」是一款干净、温暖、低噪音的中文优先社交应用。V4 在 V3（头像 / 未读通知 / CI / 生产部署）之上完成正式发布收口：**聊天发图、多图生活相册、短信验证码登录、内容安全与限流、应用商店合规与 Release 签名构建**。

技术栈：

- **Android**：Kotlin · Jetpack Compose · Material 3 · Room · DataStore · Retrofit / OkHttp WebSocket · Coil
- **Backend**：Python 3.12 · FastAPI · SQLAlchemy Async · Alembic · Pillow · JWT ·（可选）PostgreSQL + pgvector · Redis

## 功能概览

1. **引导与 AI 对话画像** — 本地昵称即可开始；3–5 轮对话生成可编辑「同频名片」。
2. **今日推荐** — 每日一批 3–5 张；卡片支持生活照轮播；划完展示「今日推荐已看完」。
3. **头像与生活相册（V4）** — 头像 + 最多 4 张生活照；联机存 `/uploads/avatars|photos/`，离线存本地。
4. **聊天发图（V4）** — 相册选图发送；气泡缩略图与全屏预览；消息类型 `text` / `image`。
5. **未读 / 通知** — 会话列表与 Tab 角标；联机新匹配 / 新消息本地通知（可关）。
6. **联机登录（V4）** — 账号密码与 **短信验证码** 双 Tab；JWT 持久化。
7. **内容安全与限流（V4）** — 昵称 / 简介 / 聊天敏感词过滤；认证、短信、匹配接口限流。
8. **合规（V4）** — 用户协议 / 隐私政策；首次启动同意弹窗；账号注销（软删）。
9. **安全** — 拉黑 / 举报后立即屏蔽。

## 项目结构

```
app/                   # Android 客户端（本地 + 联机）
backend/               # FastAPI 联机后端 + Alembic
deploy/                # 生产 docker-compose + Caddy HTTPS
.github/workflows/     # CI：pytest + Android Debug/Release / 标签发布
design/                # 应用图标源文件
DEPLOY.md              # 生产部署与上线核对清单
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
- 聊天发图：`POST /api/v1/conversations/{id}/images`
- 生活相册：`POST|DELETE /api/v1/profile/photos[/{id}]`
- 短信：`POST /api/v1/auth/sms/send` · `POST /api/v1/auth/sms/login`
- 注销：`DELETE /api/v1/account`

### 关键环境变量（V4）

| 变量 | 说明 |
|------|------|
| `SMS_PROVIDER` | `console`（默认，控制台打印验证码）/ `aliyun` / `tencent` |
| `SENSITIVE_WORDS` / `SENSITIVE_WORDS_FILE` | 扩展敏感词库 |
| `RATE_LIMIT_*` | 认证 / 短信 / 匹配限流；测试可设 `RATE_LIMIT_ENABLED=false` |
| `CHAT_IMAGE_MAX_BYTES` / `PHOTO_MAX_COUNT` | 聊天图大小与相册上限 |

完整示例见 `backend/.env.example`。

### docker-compose 一键启动

```bash
docker compose up --build
```

### 后端测试

```bash
cd backend && pip install -r requirements.txt && pytest -q
```

## 安卓端

版本：**4.0.0**（`versionCode` 4）

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew assembleRelease   # 未配置签名时为 unsigned release
# Debug APK：app/build/outputs/apk/debug/app-debug.apk
```

### Release 签名（可选）

通过环境变量注入 Keystore（勿把密钥提交进仓库）：

```bash
export QINGYU_KEYSTORE_PATH=/path/to/qingyu.jks
export QINGYU_KEYSTORE_PASSWORD=***
export QINGYU_KEY_ALIAS=qingyu
export QINGYU_KEY_PASSWORD=***
./gradlew assembleRelease
```

未设置时仍可正常 `assembleRelease`，产出 unsigned APK 并在日志中提示。

联机模式：模拟器默认 `http://10.0.2.2:8000`；真机填局域网 IP 或生产 HTTPS 域名（见 [DEPLOY.md](DEPLOY.md)）。

## 生产部署

见 **[DEPLOY.md](DEPLOY.md)**：短信 / 敏感词 / 签名打包与上线核对清单。

## CI/CD

推送或 PR 到 `main` 时运行 `backend-test` 与 `android-build`（`assembleDebug` + `assembleRelease`，上传 Debug / Release Artifact）。推送 `v*` 标签时创建 GitHub Release；若配置了 `QINGYU_KEYSTORE_BASE64` 等 Secrets，Release APK 将自动签名。

## License

MIT（示例 MVP）
