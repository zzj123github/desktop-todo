/**
 * 同步服务入口。
 *
 * 环境变量（不要把数据库口令写进代码或仓库）：
 *   SYNC_TOKEN        客户端 Bearer 口令
 *   MYSQL_HOST        默认 127.0.0.1
 *   MYSQL_PORT        默认 3306
 *   MYSQL_USER        只拥有 desktop_todo 的专用账号
 *   MYSQL_PASSWORD
 *   MYSQL_DATABASE    默认 desktop_todo
 *   BIND_HOST         默认 127.0.0.1，不要直接对公网暴露
 *   PORT              默认 8787
 *
 * 公网访问请在前面加 HTTPS 反向代理。MySQL 端口不要对客户端开放。
 */
import { createPool } from 'mysql2/promise'
import { createSyncHttpServer } from './http'
import { migrateMysql, MysqlSyncStore } from './mysqlStore'

function required(name: string): string {
  const value = process.env[name]
  if (!value) {
    console.error(`缺少环境变量 ${name}`)
    process.exit(1)
  }
  return value
}

const token = required('SYNC_TOKEN')
const user = required('MYSQL_USER')
if (process.env.MYSQL_PASSWORD === undefined) {
  console.error('缺少环境变量 MYSQL_PASSWORD')
  process.exit(1)
}

const mysqlHost = process.env.MYSQL_HOST || '127.0.0.1'
// 接口机不和库在同一台机器上，连这台云库时需要取公钥。其它公网地址仍然关闭。
const cloudDbHost = '122.152.226.133'
const pool = createPool({
  host: mysqlHost,
  port: Number(process.env.MYSQL_PORT || 3306),
  user,
  password: process.env.MYSQL_PASSWORD,
  database: process.env.MYSQL_DATABASE || 'desktop_todo',
  waitForConnections: true,
  connectionLimit: 4,
  timezone: 'Z',
  allowPublicKeyRetrieval:
    mysqlHost === '127.0.0.1' || mysqlHost === 'localhost' || mysqlHost === cloudDbHost
})

const host = process.env.BIND_HOST || '127.0.0.1'
const port = Number(process.env.PORT || 8787)

await migrateMysql(pool)
const server = createSyncHttpServer({ token, store: new MysqlSyncStore(pool) })
server.listen(port, host, () => {
  console.log(`sync server listening on http://${host}:${port}`)
})
