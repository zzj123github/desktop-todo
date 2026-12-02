# 待办同步服务

桌面、Android、iOS 只访问这个 HTTP 接口。MySQL 留在本机，客户端不拿数据库账号。

## 准备

在 MySQL 里为 `desktop_todo` 建一个专用账号（不要用 root），并允许它建表：

```sql
CREATE USER 'todo_sync'@'127.0.0.1' IDENTIFIED BY '换成新密码';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX ON desktop_todo.* TO 'todo_sync'@'127.0.0.1';
```

复制 `.env.example` 为 `.env`，填入口令和专用账号。`.env` 不要提交。

## 启动

```bash
cd sync-server
pnpm install
set -a && source .env && set +a
pnpm start
```

默认只监听 `127.0.0.1:8787`。公网用 HTTPS 反向代理转到这个端口，不要把 3306 暴露给客户端。

`GET /health` 返回 `{"ok":true}`。同步是 `POST /v1/sync`，请求头 `Authorization: Bearer <SYNC_TOKEN>`。
