/**
 * MySQL 表。同步服务启动时执行。
 * 账号只应拥有 desktop_todo 这一个库，不要使用 root。
 */
export const SCHEMA_SQL = `
CREATE TABLE IF NOT EXISTS sync_counter (
  id TINYINT NOT NULL PRIMARY KEY,
  rev BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS tasks (
  id VARCHAR(64) NOT NULL PRIMARY KEY,
  title VARCHAR(2000) NOT NULL,
  note MEDIUMTEXT NOT NULL,
  status TINYINT NOT NULL COMMENT '0 未完成，1 已完成',
  priority TINYINT NOT NULL,
  due_at BIGINT NULL,
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL,
  completed_at BIGINT NULL COMMENT '完成时刻，未完成为空',
  sort_order DOUBLE NOT NULL,
  deleted_at BIGINT NULL,
  device_id VARCHAR(64) NOT NULL,
  rev BIGINT NOT NULL,
  project_id VARCHAR(64) NULL,
  KEY idx_tasks_rev (rev)
);

CREATE TABLE IF NOT EXISTS tags (
  id VARCHAR(64) NOT NULL PRIMARY KEY,
  name VARCHAR(255) NOT NULL,
  color VARCHAR(16) NOT NULL,
  kind VARCHAR(16) NOT NULL,
  updated_at BIGINT NOT NULL,
  deleted_at BIGINT NULL,
  device_id VARCHAR(64) NOT NULL,
  rev BIGINT NOT NULL,
  KEY idx_tags_rev (rev)
);

CREATE TABLE IF NOT EXISTS task_tags (
  task_id VARCHAR(64) NOT NULL,
  tag_id VARCHAR(64) NOT NULL,
  updated_at BIGINT NOT NULL,
  deleted_at BIGINT NULL,
  rev BIGINT NOT NULL,
  PRIMARY KEY (task_id, tag_id)
);

CREATE TABLE IF NOT EXISTS links (
  id VARCHAR(64) NOT NULL PRIMARY KEY,
  task_id VARCHAR(64) NOT NULL,
  kind VARCHAR(16) NOT NULL,
  target TEXT NOT NULL,
  display_name VARCHAR(500) NOT NULL,
  sort_order INT NOT NULL,
  updated_at BIGINT NOT NULL,
  deleted_at BIGINT NULL,
  rev BIGINT NOT NULL,
  KEY idx_links_task (task_id)
);

CREATE TABLE IF NOT EXISTS views (
  id VARCHAR(64) NOT NULL PRIMARY KEY,
  name VARCHAR(255) NOT NULL,
  filter_json JSON NOT NULL,
  sort_order INT NOT NULL,
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL,
  deleted_at BIGINT NULL,
  device_id VARCHAR(64) NOT NULL,
  rev BIGINT NOT NULL,
  KEY idx_views_rev (rev)
);
`

export const ENSURE_COUNTER_SQL =
  'INSERT IGNORE INTO sync_counter (id, rev) VALUES (1, 0)'
