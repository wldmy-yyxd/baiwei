# 百味成席 API 契约（前后端并行开发依据，勿擅自改路径）

- Base: `/api`，统一响应 `{code:0,message:"ok",data:...}`，code=0 成功；业务错误 code=HTTP状态码（如400/401/403/404/409），message 中文提示。
- 鉴权：`Authorization: Bearer <JWT>`，JWT 2 小时，claims: sub=userId, username, role(USER/MERCHANT/ADMIN)。
- 金额 BigDecimal 两位小数 JSON 数字；时间 `yyyy-MM-dd HH:mm:ss` 字符串。
- 分页参数 page(1起)/size，返回 `{records,total,page,size}`。
- 运维监控：Druid 连接池监控页 `/druid`（不在 /api 下，自带登录，账号由环境变量 DRUID_LOGIN_USERNAME/PASSWORD 配置），看连接数、SQL 执行与慢查询。

## 枚举
- role: USER / MERCHANT / ADMIN
- diningType: DINE_IN(堂食) / TAKEAWAY(到店自提)
- roomStatus: ORDERING(拼单进行中) / LOCKING(结算锁定中) / SUBMITTED(已提交订单) / CANCELLED(已取消) / EXPIRED(已过期)
- memberStatus: ACTIVE / LEFT / REMOVED
- proposalStatus: VOTING / PASSED / REJECTED
- splitType: PERSONAL(按个人消费) / EQUAL(全员均摊) / CUSTOM(自定义金额)
- payStatus: UNPAID(待支付) / PARTIAL(部分支付) / PAID(已支付) / CLOSED(已关闭) / MERCHANT_TIMEOUT(商家接单超时)
- fulfillStatus: WAITING(待接单) / COOKING(制作中) / COMPLETED(已完成) / REJECTED(已拒绝)
- sharePayStatus: UNPAID / PAID
- paymentStatus: SUCCESS / REVOKED(退款)
- afterSaleType: MISSING(少送)/WRONG(错送)/QUALITY(餐品质量)/OTHER(其他)；afterSaleStatus: PENDING/PROCESSING/DONE/REJECTED
- taste: LIGHT/MILD/MEDIUM/HOT/ANY

## 接口清单
### 账户
- POST /auth/register {username,password,nickname?} → user
- POST /auth/login {username,password} → {token,user}
- POST /auth/logout
- GET /auth/me → user（含饮食偏好字段 taste,avoidTags,allergyTags,prefRemark,phone,avatar）
- PUT /users/me/profile {nickname,phone,avatar,taste,avoidTags,allergyTags,prefRemark}
- POST /users/me/cancel（逻辑注销，有待支付账单/处理中售后拒绝）

### 公开浏览（游客可用）
- GET /merchants?keyword= → 商家列表（含营业状态 open、包装费 packagingFee、diningTypes）
- GET /merchants/{id} → 商家详情
- GET /merchants/{id}/menu → {categories:[{id,name}], dishes:[{id,categoryId,name,description,tags,onSale,stockEnabled,stock,specs:[{id,name,price}]}]}
- GET /announcements → 公告列表

### 商家后台（MERCHANT）
- GET /merchant/profile；PUT /merchant/profile {name,intro,phone,open,diningTypes,packagingFee}
- GET/POST /merchant/categories；PUT/DELETE /merchant/categories/{id}
- GET/POST /merchant/dishes（body 含 specs 数组）；PUT/DELETE /merchant/dishes/{id}；POST /merchant/dishes/{id}/toggle-sale
- GET /merchant/orders（仅全员已支付）；GET /merchant/orders/{id}
- POST /merchant/orders/{id}/accept；POST /merchant/orders/{id}/reject {reason}；POST /merchant/orders/{id}/complete
- GET /merchant/after-sales；POST /merchant/after-sales/{id}/handle {action:START|DONE|REJECT, opinion}

### 管理员（ADMIN）
- GET /admin/stats → {userCount,merchantCount,roomCount,orderCount,orderAmount}
- GET /admin/users?keyword=；POST /admin/users/{id}/toggle（启用/停用）
- GET /admin/merchants；POST /admin/merchants {username,password,merchantName,intro,phone}（建商家账号+主体）；POST /admin/merchants/{id}/toggle
- GET/POST /admin/announcements；PUT/DELETE /admin/announcements/{id}
- GET/POST /admin/help-docs；PUT/DELETE /admin/help-docs/{id}（AI 知识库）
- GET /admin/audit-logs；GET /admin/after-sales；POST /admin/after-sales/{id}/handle {action,opinion}

### 房间
- POST /rooms {name,merchantId,diningType,plannedCount(2-8),budget,deadline} → room（含 inviteCode）
- GET /rooms/mine → 我参与的房间列表
- POST /rooms/join {inviteCode} → room
- GET /rooms/{id} → {room,members:[{userId,username,nickname,owner,joinTime,personalTotal,hasOrdered,publicShare}],myCart:[cartItem],publicCart:[cartItem],proposals:[proposal],budget:{total,used,remaining,overBudget,perCapita},orderId}
  - cartItem: {id,dishId,dishName,specId,specName,price,priceChanged,quantity,remark,version,ownerId,publicItem}
  - proposal: {id,proposerId,proposerName,dishId,dishName,specId,specName,price,quantity,status,deadline,voterCount,supportCount,opposeCount,myVote(true/false/null)}
- PUT /rooms/{id}/settings {budget?,deadline?}（发起人）
- POST /rooms/{id}/reset-invite（发起人，仅一次）
- POST /rooms/{id}/leave；POST /rooms/{id}/remove-member {userId}；POST /rooms/{id}/transfer-owner {userId}；POST /rooms/{id}/cancel
- POST /rooms/{id}/public-share {participate:boolean}

### 购物车与投票
- POST /rooms/{id}/cart/items {dishId,specId,quantity,remark?}（个人购物车，自动合并同菜品规格）
- PUT /rooms/{id}/cart/items/{itemId} {quantity,remark?,version}（乐观锁，冲突409「数据已更新，请刷新后重试」）
- DELETE /rooms/{id}/cart/items/{itemId}?version=
- POST /rooms/{id}/proposals {dishId,specId,quantity}
- POST /rooms/{id}/proposals/{pid}/vote {support:true/false/null}（null=撤票）

### 结算与订单
- GET /rooms/{id}/checkout-preview → {itemsTotal,publicTotal,packagingFee,discount(0),payableTotal,budget,overBudget,priceChanges:[{dishName,oldPrice,newPrice}],members:[{userId,nickname,personalTotal,publicShareAmount,packagingShare,estimatedPay}]}
- POST /rooms/{id}/lock {splitType,confirmOverBudget,customAmounts?:[{userId,amount}],idempotencyKey?} → order（发起人；校验失败400且data.errors为菜品级错误数组，房间恢复拼单）
- GET /orders/mine；GET /orders/{id} → {order,items:[快照],shares:[{userId,nickname,amount,discountAmount,tailAmount,payStatus,payerId,payerNickname,paidByOther}]（成员可见全桌账单金额/状态/实际付款人，个人菜品明细仍仅本人可见）,myShare}
- POST /orders/{id}/pay {idempotencyKey?} → {paymentNo,amount,payTime,status,payerId}（付自己的账单，幂等：重复返回原结果）
- POST /orders/{id}/pay-for {targetUserId,idempotencyKey?} → 同上（代付：替本订单另一成员付整份账单；付款人须为本订单成员，金额以服务端账单为准不接受前端金额；目标已付返回409「该成员账单已支付」）
- POST /orders/{id}/pay-all {idempotencyKey?} → {payments:[...],count,totalAmount}（一次付清全桌所有未付账单含自己，已付跳过不重复扣；同一订单锁+事务内完成；全桌已付清返回409）
- POST /orders/{id}/after-sales（multipart: orderItemId,type,description,images[]≤3张JPG/PNG≤5MB）
- GET /after-sales/mine

### AI（只读，限流10次/分钟/用户）
- POST /ai/chat {message,roomId?} → {reply,toolUsed}
- POST /ai/recommend {roomId} → {items:[{dishName,specName,price,quantity,subtotal,reason}],totalEstimate,note}
- POST /ai/room-names {merchantId,plannedCount(2-8),diningType(DINE_IN/TAKEAWAY),extraRequirement?} → {names:[3个候选名],source(llm/rule)}（AI房间起名，只读；大模型输出经长度/去重/敏感词校验，不合格降级规则引擎按商家/菜系/人数/时段/场景组合）
- GET /ai/history；DELETE /ai/history

### 通知
- GET /notifications；POST /notifications/{id}/read

### WebSocket
- 连接 `ws://host/ws/rooms/{roomId}?token=<JWT>`，服务端推送 JSON {type:"CART_CHANGED|PROPOSAL_CHANGED|VOTE_CHANGED|MEMBER_CHANGED|ORDER_CHANGED|ROOM_CHANGED",roomId,ts}，客户端收到后重新拉取 GET /rooms/{id}。

## 演示账号（种子数据）
- 管理员 admin / admin123
- 商家 merchant1 / merchant123（绑定商家「川香小馆」）
- 普通用户 user1/user2/user3 / user123456
- 商家「川香小馆」含≥4分类、≥12菜品（主食/热菜/蔬菜/汤品/凉菜），每菜品1-2规格，部分启用库存，包装费2.00。
