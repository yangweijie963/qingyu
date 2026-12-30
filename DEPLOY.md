# 轻遇 Qingyu — 生产部署指南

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

## 3. 一键启动

```bash
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml up -d --build
```

服务组成：

| 服务 | 作用 |
|------|------|
| `postgres` | PostgreSQL + pgvector |
| `redis` | 缓存与 WebSocket 跨进程广播 |
| `backend` | FastAPI；启动时执行 `alembic upgrade head` |
| `caddy` | 自动申请 HTTPS，反代 REST / `/uploads` / `/ws/chat` |

验证：

```bash
curl -fsS https://你的域名/healthz
curl -fsS https://你的域名/readyz
```

应分别返回 `"status":"ok"` 与 `"status":"ready"`。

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

初始迁移覆盖现有表结构，并为 V3 补齐：

- `profiles.avatar_url`（若缺失）
- `conversations.user_a_last_read_msg_id` / `user_b_last_read_msg_id`

## 5. 安卓端连接

1. 安装 Debug / Release APK（CI Artifact 名为 `qingyu-debug.apk`）。
2. 打开 App → **我的** → **联机模式**。
3. 开启联机开关，后端地址填：

   ```text
   https://你的域名
   ```

   （不要带尾部斜杠；不要写端口，Caddy 已监听 443。）

4. 注册 / 登录后即可使用每日推荐、头像上传与 WebSocket 实时聊天。
5. 在 **我的** 中可开关「通知提醒」（Android 13+ 会请求通知权限）。

## 6. 常用运维

```bash
# 查看日志
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml logs -f backend

# 滚动更新后端
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml up -d --build backend

# 备份数据库
docker compose --env-file deploy/.env.prod -f deploy/docker-compose.prod.yml exec -T postgres \
  pg_dump -U qingyu qingyu > qingyu-$(date +%F).sql
```

头像文件保存在 `backend` 容器卷 `/srv/data/uploads/avatars/`，经 Caddy 以 `https://域名/uploads/avatars/...` 对外提供。

## 7. 开发环境对照

本地零依赖开发仍可用仓库根目录的 `docker-compose.yml`（宿主机 `8000`）或：

```bash
cd backend && uvicorn app.main:app --reload --port 8000
```

详见 [README.md](README.md)。
