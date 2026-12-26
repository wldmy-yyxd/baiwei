# 百味成席 后端

Java 21 + Spring Boot 3.3 + Spring Security + MyBatis-Plus 3.5 + MySQL 8 + WebSocket + springdoc-openapi。

## 启动

前置：JDK 21、Maven 3.9+、MySQL 8（本地 3306，库 `baiwei` 与表启动时自动创建，无内置账号与种子数据）。启动前必须设置环境变量 `DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`（至少32位）；首次创建管理员另设 `ADMIN_USERNAME`、`ADMIN_PASSWORD`。

```bash
cd backend
mvn spring-boot:run
# 或打包运行
mvn -DskipTests package && java -jar target/baiwei-backend-1.0.0.jar
```

- API Base：`http://localhost:8080/api`，统一响应 `{code,message,data}`，code=0 成功。
- Swagger：默认关闭，`SWAGGER_ENABLED=true` 后访问 `http://localhost:8080/swagger-ui.html`
- WebSocket：`ws://localhost:8080/ws/rooms/{roomId}?token=<JWT>`
- Maven 已配置阿里云镜像（`pom.xml` repositories + `.mvn/settings.xml`，`.mvn/maven.config` 自动引用）。

## 配置（环境变量）

| 变量 | 默认 | 说明 |
|---|---|---|
| `DB_USERNAME` / `DB_PASSWORD` | 无（必填） | MySQL 账号 |
| `SERVER_PORT` | 8080 | 端口 |
| `JWT_SECRET` | 无（必填，至少32位） | JWT 签名密钥，未设置拒绝启动 |
| `ADMIN_USERNAME` / `ADMIN_PASSWORD` | 空 | 首次启动创建管理员（已存在不修改） |
| `SWAGGER_ENABLED` | false | 是否开启 Swagger |
| `DRUID_MONITOR_ENABLED` / `DRUID_LOGIN_PASSWORD` | false / 空 | Druid 监控页开关与登录密码 |
| `PAY_TIMEOUT_MINUTES` | 15 | 支付超时（测试可调小，如 1） |
| `ACCEPT_TIMEOUT_MINUTES` | 10 | 商家接单超时（测试可调小） |
| `UPLOAD_DIR` | uploads | 售后图片目录 |
| `AI_API_KEY` / `AI_BASE_URL` / `AI_MODEL` | 空 | 预留大模型配置；无 Key 时 AI 走规则引擎降级 |

Redis：已引入依赖但默认关闭（`baiwei.redis.enabled=false`，自动配置已排除、health indicator 关闭），令牌失效列表为内存实现，Redis 不可用不影响启动。

## 测试

```bash
mvn test   # 分摊算法 + 投票/状态机纯单元测试，不依赖 MySQL
```
