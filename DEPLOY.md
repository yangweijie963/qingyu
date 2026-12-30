# 轻遇 Qingyu — 生产部署指南（V4）

在一台普通 Linux 云服务器上，用 Docker Compose + Caddy 约 5 分钟拉起带 **HTTPS** 的生产服务，并让安卓端通过域名联机。

## 前置条件

- 一台可访问公网的 Linux 服务器（2 核 2G 起）
- 域名已 **A 记录** 解析到该服务器公网 IP（用于 Let's Encrypt 证书）
- 已安装 [Docker](https://docs.docker.com/engine/install/) 与 Docker Compose 插件
- 安全组 / 防火墙放行 **80**、**443**

## 1. 拉取代码

```bash
git clone https://github.com/yangweijie963/qingyu.git
cd qingyu
```

## 2. 填写生产环境变量

```bash
cp deploy/.env.prod.example deploy/.env.prod
nano deploy/.env.prod   # 或 vim
```

必填项：

| 变量 | 说明 |
|------|------|
| `QINGYU_DOMAIN` | 域名，如 `meet.example.com` |
| `POSTGRES_PASSWORD` | 数据库密码 |
| `JWT_SECRET` | 长随机串，可用 `python3 -c "import secrets; print(secrets.token_urlsafe(48))"` |

### V4 建议补充

| 变量 | 说明 |
|------|------|
| `SMS_PROVIDER` | 生产建议 `aliyun` 或 `tencent`；未接网关前可用 `console`（仅日志打印验证码，**勿用于正式上线**） |
| `SMS_ACCESS_KEY` / `SMS_ACCESS_SECRET` / `SMS_SIGN_NAME` / `SMS_TEMPLATE_CODE` | 短信通道凭证 |
| `SENSITIVE_WORDS` 或 `SENSITIVE_WORDS_FILE` | 扩展敏感词（逗号/换行分隔或词库文件路径） |
| `RATE_LIMIT_ENABLED` | 生产保持 `true` |
| `UPLOAD_DIR` | 建议绝对路径，如 `/srv/data/uploads` |

完整键名见 `backend/.env.example` 与 `deploy/.env.prod.example`。

## 3. 一键启动

```bash
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml up -d --build
```

服务组成：

| 服务 | 作用 |
|------|------|
| `postgres` | PostgreSQL + pgvector |
| `redis` | 缓存、WebSocket 广播与限流计数 |
| `backend` | FastAPI；启动时执行 `alembic upgrade head` |
| `caddy` | 自动申请 HTTPS，反代 REST / `/uploads` / `/ws/chat` |

验证：

```bash
curl -fsS https://你的域名/healthz
curl -fsS https://你的域名/readyz
```

应分别返回 `"status":"ok"` 与 `"status":"ready"`，且 `version` 以 `4.` 开头。

## 4. 数据库迁移

生产镜像入口已包含：

```bash
alembic upgrade head && uvicorn ...
```

本地或单独升级：

```bash
cd backend
export DATABASE_URL=postgresql+asyncpg://qingyu:密码@主机:5432/qingyu
alembic upgrade head
```

迁移说明：

- V3：`profiles.avatar_url`、会话已读游标
- V4：`messages.message_type` / `image_url`、`profile_photos` 表、`users.deleted_at`

## 5. 安卓端连接

1. 安装 Debug / Release APK（CI Artifact：`qingyu-debug.apk`、`qingyu-release.apk`）。
2. 首次启动阅读并同意《用户协议》《隐私政策》。
3. 打开 App → **我的** → **联机模式**。
4. 开启联机开关，后端地址填：

   ```text
   https://你的域名
   ```

   （不要带尾部斜杠；不要写端口，Caddy 已监听 443。）

5. 使用 **账号密码** 或 **短信验证码** 登录后即可推荐、相册、聊天发图与 WebSocket。
6. **我的 → 账号与安全** 可注销账号；**关于轻遇** 可再次打开协议页。

## 6. Release 签名打包

本地或 CI：

```bash
export QINGYU_KEYSTORE_PATH=/path/to/qingyu.jks
export QINGYU_KEYSTORE_PASSWORD=***
export QINGYU_KEY_ALIAS=qingyu
export QINGYU_KEY_PASSWORD=***
./gradlew assembleRelease
```

GitHub Actions Secrets（标签 `v*` 发布自动签名）：

| Secret | 说明 |
|--------|------|
| `QINGYU_KEYSTORE_BASE64` | `.jks` / `.keystore` 的 base64 |
| `QINGYU_KEYSTORE_PASSWORD` | 仓库密码 |
| `QINGYU_KEY_ALIAS` | 别名 |
| `QINGYU_KEY_PASSWORD` | 密钥密码 |

未配置时 CI 仍会构建 **unsigned** Release APK，并上传 Artifact。

## 7. 上线核对清单

- [ ] `JWT_SECRET` 已设置为强随机值，且不会随容器重建丢失
- [ ] `SMS_PROVIDER` 已切换到真实通道（非 console）或明确接受仅内测
- [ ] 敏感词库已按业务补充（`SENSITIVE_WORDS` / 文件）
- [ ] 限流开启；必要时调高匹配接口阈值
- [ ] `alembic upgrade head` 已在生产库成功（含 V4 列/表）
- [ ] `/uploads/avatars`、`/uploads/chat`、`/uploads/photos` 可经 HTTPS 访问
- [ ] 安卓联机地址为 `https://域名`；验证码登录与发图冒烟通过
- [ ] 用户协议 / 隐私政策可打开；注销账号可走通
- [ ] Release APK 已用正式 Keystore 签名（应用商店包）
- [ ] 备份策略：Postgres dump + uploads 卷

## 8. 常用运维

```bash
# 查看日志
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml logs -f backend

# 滚动更新后端
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml up -d --build backend

# 备份数据库
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml exec -T postgres \
  pg_dump -U qingyu qingyu > qingyu-$(date +%F).sql
```

媒体文件保存在 `backend` 容器卷 `/srv/data/uploads/{avatars,chat,photos}/`，经 Caddy 以 `https://域名/uploads/...` 对外提供。

## 9. 开发环境对照

本地零依赖开发仍可用仓库根目录的 `docker-compose.yml`（宿主机 `8000`）或：

```bash
cd backend && uvicorn app.main:app --reload --port 8000
```

短信联调：`SMS_PROVIDER=console` 时接口会返回 `dev_code`，控制台同步打印验证码。

详见 [README.md](README.md)。
