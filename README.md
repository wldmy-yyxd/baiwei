# 百味成席（BaiWei）

多人协同拼单点餐平台：创建聚餐房间、邀请好友加入、各点各的个人菜品、投票决定公共菜、按规则分摊、在线支付、商家接单制作，再加一个只读 AI 助手帮你查订单、解释费用、推荐搭配。一桌好菜，众人成席。

> 支付方式为**在线支付**：成员各自支付、代付或一次付清全桌，超时未付清自动关单并退款；用餐方式支持**堂食**与**到店自提**。

## 功能概览

- **账户**：注册/登录（JWT 2 小时）、连续 5 次登录失败锁定 15 分钟、饮食偏好（口味/忌口/过敏原）、逻辑注销。
- **商家与菜品**：商家维护分类、菜品、规格、库存（可选数量库存）、上下架、营业状态、包装费。
- **聚餐房间**：计划人数 2–8 人、总预算（软约束，超预算警告）、8 位邀请码（可重置一次）、成员退出/移除/转让发起人。
- **协同点餐**：个人购物车互相独立；公共菜品提议投票（支持票严格过半通过，5 分钟截止）；WebSocket 实时推送变更。
- **结算分摊**：发起人锁定生成唯一订单与快照；三种分摊（按个人消费 / 全员均摊 / 自定义金额），尾差逐分分配，账单合计与应付总额精确相等。
- **在线支付与代付**：成员可各自支付自己的账单，也可帮未付成员代付、或一次付清全桌（请客）；账单区分归属人与实际付款人，15 分钟内付清；部分支付、超时关单退款、重复/并发支付只成功一次。
- **商家履约**：全员支付后商家接单 → 制作中 → 已完成（不可跳步/回退）；拒单填原因；10 分钟接单超时标记。
- **售后**：制作中/已完成后 24 小时内申请（少送/错送/质量/其他，最多 3 张图片），商家/管理员处理，审核通过后按规则退款。
- **AI 助手（只读）**：基于帮助文档知识库答疑、按预算与偏好推荐菜品、查询本人订单与费用解释、建房时 AI 起名给 3 个候选房间名；不能下单、支付、改购物车。
- **管理员**：用户/商家启停、建商家账号、公告与帮助文档（AI 知识库）维护、审计日志、数据统计。

## 技术栈

| 层 | 技术 |
|---|---|
| 前端 | Vue 3 + TypeScript + Element Plus + Pinia + Vue Router + Axios（Vite） |
| 后端 | Java 21 + Spring Boot 3.x + Spring Security（JWT）+ MyBatis-Plus，模块化单体 |
| 数据库 | MySQL 8（utf8mb4）+ Druid 连接池（监控页 `/druid` 默认关闭，设置环境变量后开启） |
| 实时 | WebSocket（房间变更事件推送，客户端收到后重新拉取） |
| AI | OpenAI 兼容大模型 API（默认 DeepSeek，JDK HttpClient 调用，无 Key/失败时自动降级规则引擎） |
| 缓存 | Redis（可选，仅作缓存/加速；未安装不影响启动与核心功能） |
| 文档 | Swagger / OpenAPI（默认关闭） |

## 环境要求（Windows）

- **JDK 21**（`java -version` 确认；IDEA 里 Project SDK 也要选 21）
- **IntelliJ IDEA**（打开后端工程）+ Maven（可用 IDEA 自带）
- **MySQL 8**（本地服务已启动，能用 root 登录）
- **Node.js** 18+ 与 npm（`node -v` / `npm -v` 确认）
- 浏览器：Chrome / Edge 最新稳定版

## 数据库准备

后端启动时自动建库 `baiwei`（utf8mb4）与全部 20 张表，无内置账号与种子数据。数据库连接通过环境变量提供（必填，无默认值）：`DB_USERNAME`、`DB_PASSWORD`。也可手动执行 `sql/schema.sql` 建表。

首次部署创建管理员：设置环境变量 `ADMIN_USERNAME` 与 `ADMIN_PASSWORD`（至少 8 位）后启动后端，管理员账号不存在时自动创建一次；已存在则不修改。商家账号由管理员在后台创建，普通用户自行注册。

## 后端启动

启动前设置环境变量（PowerShell 示例，值替换为自己的）：

```powershell
$env:DB_USERNAME="数据库用户名"
$env:DB_PASSWORD="数据库密码"
$env:JWT_SECRET="至少32位随机字符串"
$env:ADMIN_USERNAME="管理员用户名"   # 仅首次创建管理员需要
$env:ADMIN_PASSWORD="管理员密码"     # 至少8位
mvn spring-boot:run
```

后端端口 **8080**，接口基址 `http://localhost:8080/api`。`DB_USERNAME`/`DB_PASSWORD`/`JWT_SECRET` 未设置时后端拒绝启动并打印原因。

可选环境变量：`AI_API_KEY` / `AI_BASE_URL` / `AI_MODEL`（大模型，见下）、`CORS_ALLOWED_ORIGINS`、`SWAGGER_ENABLED=true`（开启 Swagger 接口文档，默认关闭）、`DRUID_MONITOR_ENABLED=true` + `DRUID_LOGIN_PASSWORD`（开启 Druid 监控页 `/druid`，默认关闭，登录用户名 `DRUID_LOGIN_USERNAME` 默认 admin）。

### 接入真大模型（AI 助手）

AI 助手已接入 OpenAI 兼容接口的真大模型，默认 **DeepSeek**（`deepseek-chat`）。配菜推荐与知识问答由大模型生成：推荐时后端把当前商家在售菜品、忌口/过敏、人数、预算喂给模型，模型只能从给定菜品中选，返回的 dishId/specId 会逐项校验、价格一律用数据库真实价格；问答只依据帮助文档知识库回答；订单查询与费用解释始终由后端真实数据计算。越权/写操作指令在调用模型前就被拦截，AI 保持只读。

在 PowerShell 里设置环境变量后启动后端（Key 只放环境变量，不要写进代码或提交到仓库）：

```powershell
$env:AI_API_KEY="你的DeepSeek API Key"
mvn spring-boot:run
```

换其他 OpenAI 兼容服务只需改两个变量，例如通义千问：

```powershell
$env:AI_API_KEY="你的通义千问 API Key"
$env:AI_BASE_URL="https://dashscope.aliyuncs.com/compatible-mode/v1"
$env:AI_MODEL="qwen-plus"
mvn spring-boot:run
```

降级策略：不设置 `AI_API_KEY`、模型调用失败/超时（15 秒）或返回不合法时，AI 自动降级到内置规则引擎（规则推荐/知识库匹配答疑），接口结构不变、核心业务不受影响。响应中的 `source` 字段标明来源：`llm` 为大模型生成，`rule` 为规则引擎。启动日志会打印 AI 是否已启用大模型（不打印 Key）。

## 前端启动

```bat
cd frontend
npm install
npm run dev
```

前端端口 **5173**，浏览器打开 `http://localhost:5173`。开发环境下前端通过代理把 `/api` 转发到后端 8080，请先启动后端。

## 使用流程

1. 管理员登录后台，创建商家账号；商家登录维护分类、菜品与规格。
2. 用户注册登录，选商家创建聚餐房间（2–8 人），把 8 位邀请码发给同伴加入。
3. 各自加个人菜品；公共菜品发起提议投票，过半通过后进入公共购物车。
4. 发起人锁定结算、选择分摊方式生成订单；成员各自支付、代付或一次付清全桌。
5. 全员支付后商家接单 → 制作中 → 已完成；成员可申请售后，AI 助手可查订单、解释费用、推荐搭配。

## 常见问题

- **端口占用（8080 / 5173）**：关掉占用程序，或改后端 `application.yml` 的 `server.port` / 前端 `vite.config` 的端口；Windows 查占用：`netstat -ano | findstr :8080`，再在任务管理器按 PID 结束进程。
- **MySQL 未启动**：服务里启动 MySQL80 服务，或 `net start MySQL80`（服务名以本机为准）；先用 `mysql -uroot -p` 验证能登录。
- **数据库连接失败**：确认已设置环境变量 `DB_USERNAME`/`DB_PASSWORD` 且与 MySQL 实际账号一致；报错 `Access denied` 基本就是这个问题。
- **Redis 未装**：不影响。Redis 只是可选缓存层，未安装时后端自动降级，核心点餐/结算/支付照常。
- **AI 无 Key / 模型不可用**：AI 自动降级到规则引擎（规则答疑/推荐，响应 `source=rule`），预算计算、订单查询等非 AI 功能不受影响；按上文「接入真大模型」设置 `AI_API_KEY` 后重启后端即可启用大模型（`source=llm`）。
- **前端页面空白或接口 404**：确认后端已启动在 8080、前端是 `npm run dev` 的 5173；清浏览器缓存或看浏览器控制台网络请求。
- **登录提示账号锁定**：连续 5 次密码错误会锁定 15 分钟，等锁定到期后再试。
- **邀请码加入失败**：检查是否过期（超过拼单截止时间）、房间是否已满 8 人、邀请码是否被发起人重置过（旧码失效）。

## 目录结构

```
baiwei/
├── backend/                 # Spring Boot 后端（IDEA 打开此目录）
├── frontend/                # Vue 3 前端（npm install && npm run dev）
├── sql/
│   └── schema.sql           # MySQL 8 建库建表（20 张表）
└── README.md
```
