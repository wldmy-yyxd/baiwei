# 百味成席 后端

Java 21 + Spring Boot 3.3 + Spring Security + MyBatis-Plus 3.5 + MySQL 8 + WebSocket + springdoc-openapi。

## 启动

前置：JDK 21、Maven 3.9+、MySQL 8（本地 3306，库 `baiwei` 会自动创建，表与种子数据首次启动自动初始化，幂等）。

```bash
cd backend
mvn spring-boot:run
# 或打包运行
mvn -DskipTests package && java -jar target/baiwei-backend-1.0.0.jar
```

- API Base：`http://localhost:8080/api`，统一响应 `{code,message,data}`，code=0 成功。
- Swagger：`http://localhost:8080/swagger-ui.html`
- WebSocket：`ws://localhost:8080/ws/rooms/{roomId}?token=<JWT>`
- Maven 已配置阿里云镜像（`pom.xml` repositories + `.mvn/settings.xml`，`.mvn/maven.config` 自动引用）。

## 配置（环境变量）

| 变量 | 默认 | 说明 |
|---|---|---|
| `DB_USERNAME` / `DB_PASSWORD` | root / root | MySQL 账号 |
| `SERVER_PORT` | 8080 | 端口 |
| `JWT_SECRET` | 内置演示值 | JWT 签名密钥，生产须更换 |
| `PAY_TIMEOUT_MINUTES` | 15 | 支付超时（测试可调小，如 1） |
| `ACCEPT_TIMEOUT_MINUTES` | 10 | 商家接单超时（测试可调小） |
| `UPLOAD_DIR` | uploads | 售后图片目录 |
| `AI_API_KEY` / `AI_BASE_URL` / `AI_MODEL` | 空 | 预留大模型配置；无 Key 时 AI 走规则引擎降级 |

Redis：已引入依赖但默认关闭（`baiwei.redis.enabled=false`，自动配置已排除、health indicator 关闭），令牌失效列表为内存实现，Redis 不可用不影响启动。

## 演示账号（首次启动自动创建）

- 管理员 `admin / admin123`
- 商家 `merchant1 / merchant123`（川香小馆，5 分类 14 菜品，包装费 2.00）
- 用户 `user1`、`user2`、`user3` / `user123456`

## 测试

```bash
mvn test   # 分摊算法 + 投票/状态机纯单元测试，不依赖 MySQL
```
