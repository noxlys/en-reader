# 青页阅读 · 内容后台

纯 Python 标准库（3.9+），无需安装依赖。包含三部分：

- **公开文章接口**：客户端「我的 → 文章来源」填写的地址。
- **管理 API 与网页后台** `/admin`：增删改、发布/下架、排序、合集、批量导入导出、校验。
- **命令行**：`import`、`export`、`validate`、`seed`。

校验规则逐条对应客户端 [Feed.java](../app/src/main/java/org/greenleaf/reader/Feed.java)（字段长度、`word` 必须出现在 `en` 中、选择题范围等），后台放行的内容客户端一定能解析。修改客户端校验时请同步 [schema.py](schema.py)。

## 运行

```sh
export GREENLEAF_ADMIN_TOKEN="至少16位的随机串"   # 不设置则每次启动生成临时令牌并打印
python3 server/app.py seed                         # 可选：载入4篇内置样文并发布
python3 server/app.py serve --port 8780            # 默认只监听 127.0.0.1
```

数据保存在 `greenleaf.db`（SQLite，可用 `--db` 或 `GREENLEAF_DB` 指定，已在 .gitignore）。打开 `http://127.0.0.1:8780/admin`，输入令牌进入。令牌只保存在浏览器会话中，退出或关闭标签页即清除。

**部署**：客户端要求 HTTPS，且不跟随重定向。请用 Nginx/Caddy 等反向代理终止 TLS，转发到本服务，不要直接把 `--host 0.0.0.0` 暴露到公网。`/admin` 页面本身不鉴权（只是静态页），所有 `/admin/api/*` 都需要令牌；如需进一步限制，可在代理层对 `/admin` 加 IP 白名单。

## 合集（重要）

客户端一次整包替换，**最多 100 篇、2 MiB**。大型文库必须拆成多个合集，每个合集一个地址：

| 地址 | 内容 |
|---|---|
| `/articles.json` | 合集 `default` |
| `/c/<合集名>/articles.json` | 指定合集，名称为 1–32 位小写字母、数字、`_`、`-` |

只有「已发布」文章会下发，顺序即后台排序，首篇作为客户端首页的「今日精读」。超过上限的文章不会下发，后台页面会提示被丢弃的数量。合集内没有已发布文章时返回 404，客户端会保留原列表。

## 批量导入

文章需整理成客户端的 JSON 结构（见主 README「文章接口」）。支持 JSON 数组、单个对象、`.jsonl`，或包含这些文件的目录。

```sh
python3 server/app.py validate ./articles                       # 只校验，不写库
python3 server/app.py import ./articles --collection cet4      # 导入为草稿
python3 server/app.py import ./articles --collection cet4 --publish --replace
python3 server/app.py export backup.json
```

逐篇校验，合法的照常入库，非法的在报告里列出（序号、id、原因），修好后再导一次即可；已存在的 id 默认跳过，`--replace` 覆盖（保留发布状态和位置）。整个导入在一个事务中，中途异常会整体回滚。网页后台的「批量导入」功能相同。

## 管理 API

所有请求带 `Authorization: Bearer <令牌>`，JSON 进出。

| 方法 路径 | 说明 |
|---|---|
| `GET /admin/api/articles?collection=&q=` | 列表摘要 |
| `GET/PUT/DELETE /admin/api/articles/{id}` | 读取 / 创建或覆盖（新建为草稿，`?collection=` 指定合集）/ 删除 |
| `POST /admin/api/articles/{id}/publish` | `{"published": true}` |
| `POST /admin/api/articles/{id}/collection` | `{"collection": "cet4"}`，移到合集末尾 |
| `POST /admin/api/order` | `{"collection": "x", "ids": [...]}`，列出的排最前 |
| `POST /admin/api/import?collection=&publish=1&replace=1` | 请求体为数组或单个对象 |
| `POST /admin/api/validate` | 只校验 |
| `GET /admin/api/export?collection=` | 导出全部（含草稿） |
| `GET /admin/api/collections`、`/status` | 合集统计、各合集实际下发量 |

## 测试

```sh
python3 -m unittest discover -s server/tests -v
```

## 内容版权

后台不限制来源，但导入的文章、译文、讲解和题目必须是你拥有或已获授权分发的内容。第三方商业应用的题库、课文和讲解通常受版权保护，未经许可放进公开发布的应用或接口存在法律风险，请在导入前自行确认授权。
