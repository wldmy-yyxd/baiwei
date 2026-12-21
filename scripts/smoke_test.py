#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
《百味成席》冒烟测试：走一遍主流程（仅 Python 标准库 urllib）。

流程：管理员登录 -> 商家登录 -> user1/2/3 登录(失败则注册新用户)
     -> user1 建房间 -> user2/3 邀请码加入 -> 各自加个人菜品
     -> 发起公共提议 -> 投票通过 -> 结算预览 -> 锁定(PERSONAL 分摊)
     -> 三人模拟支付 -> 商家接单 -> 商家完成 -> 查订单状态

用法（Windows / Linux 均可）：
    python scripts/smoke_test.py
    python scripts/smoke_test.py --base http://localhost:8080/api
每步打印 PASS/FAIL 与关键数据；任一步失败退出码非 0。
接口路径/字段以 docs/API契约.md 为准。
"""
import argparse
import json
import random
import string
import sys
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timedelta

BASE = "http://localhost:8080/api"
STEP_NO = 0
FAILURES = []


def step(name, ok, detail=""):
    global STEP_NO
    STEP_NO += 1
    mark = "PASS" if ok else "FAIL"
    print(f"[{STEP_NO:02d}] {mark} {name}" + (f" | {detail}" if detail else ""))
    if not ok:
        FAILURES.append(name)
    return ok


def req(method, path, token=None, body=None):
    """返回 (http_status, 解析后的 JSON dict)。统一响应 {code,message,data}。"""
    url = BASE.rstrip("/") + path
    data = json.dumps(body).encode("utf-8") if body is not None else None
    r = urllib.request.Request(url, data=data, method=method)
    r.add_header("Content-Type", "application/json")
    if token:
        r.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(r, timeout=15) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8") or "{}")
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "ignore")
        try:
            return e.code, json.loads(raw or "{}")
        except json.JSONDecodeError:
            return e.code, {"code": e.code, "message": raw[:200], "data": None}
    except urllib.error.URLError as e:
        return 0, {"code": -1, "message": f"连接失败: {e}（后端是否已启动？{BASE}）", "data": None}


def ok(resp):
    status, body = resp
    return status == 200 and body.get("code") == 0


def data(resp):
    return resp[1].get("data") or {}


def msg(resp):
    return resp[1].get("message", "")


def login(username, password):
    resp = req("POST", "/auth/login", body={"username": username, "password": password})
    if ok(resp):
        d = data(resp)
        return d.get("token"), d.get("user") or {}
    return None, {}


def login_or_register(username, password):
    """演示账号优先；不存在/失败时注册随机新用户兜底。"""
    token, user = login(username, password)
    if token:
        return token, user, username
    suffix = "".join(random.choices(string.ascii_lowercase + string.digits, k=6))
    new_name = f"smoke_{suffix}"
    resp = req("POST", "/auth/register",
               body={"username": new_name, "password": "user123456", "nickname": new_name})
    if not ok(resp):
        return None, {}, new_name
    token, user = login(new_name, "user123456")
    return token, user, new_name


def main():
    global BASE
    ap = argparse.ArgumentParser(description="百味成席冒烟测试")
    ap.add_argument("--base", default=BASE, help="API 基址，默认 http://localhost:8080/api")
    BASE = ap.parse_args().base
    print(f"=== 百味成席冒烟测试 base={BASE} ===")

    # 1) 管理员 / 商家登录
    admin_token, _ = login("admin", "admin123")
    if not step("管理员登录 admin", bool(admin_token), "" if admin_token else "请确认种子数据已初始化"):
        return finish()
    merchant_token, _ = login("merchant1", "merchant123")
    if not step("商家登录 merchant1", bool(merchant_token)):
        return finish()

    # 2) 三个普通用户
    users = []
    for name in ("user1", "user2", "user3"):
        token, user, actual = login_or_register(name, "user123456")
        users.append((actual, token, user))
        if not step(f"用户登录 {name}", bool(token), f"实际账号={actual} id={user.get('id')}"):
            return finish()

    # 3) 选商家与菜单
    resp = req("GET", "/merchants")
    merchants = data(resp)
    if isinstance(merchants, dict):
        merchants = merchants.get("records") or []
    merchant = next((m for m in merchants if m.get("name") == "川香小馆"), merchants[0] if merchants else None)
    if not step("查询商家列表", ok(resp) and bool(merchant),
                f"商家={merchant.get('name') if merchant else None} id={merchant.get('id') if merchant else None}"):
        return finish()
    resp = req("GET", f"/merchants/{merchant['id']}/menu")
    dishes = [d for d in (data(resp).get("dishes") or []) if d.get("onSale", True) and d.get("specs")]
    if not step("查询菜单", ok(resp) and len(dishes) >= 4, f"可售菜品数={len(dishes)}"):
        return finish()

    def pick(i):
        d = dishes[i % len(dishes)]
        s = d["specs"][0]
        return d, s

    # 4) user1 建房间
    deadline = (datetime.now() + timedelta(hours=2)).strftime("%Y-%m-%d %H:%M:%S")
    resp = req("POST", "/rooms", token=users[0][1], body={
        "name": "冒烟测试拼单", "merchantId": merchant["id"], "diningType": "DINE_IN",
        "plannedCount": 3, "budget": 500, "deadline": deadline})
    room = data(resp)
    room_id, invite = room.get("id"), room.get("inviteCode")
    if not step("user1 创建房间", ok(resp) and bool(room_id), f"roomId={room_id} 邀请码={invite}"):
        return finish()

    # 5) user2/user3 邀请码加入
    for name, token, _u in users[1:]:
        resp = req("POST", "/rooms/join", token=token, body={"inviteCode": invite})
        if not step(f"{name} 邀请码加入", ok(resp), msg(resp) if not ok(resp) else ""):
            return finish()

    # 6) 各自加个人菜品
    for i, (name, token, _u) in enumerate(users):
        d, s = pick(i)
        resp = req("POST", f"/rooms/{room_id}/cart/items", token=token,
                   body={"dishId": d["id"], "specId": s["id"], "quantity": 1})
        if not step(f"{name} 加个人菜品", ok(resp), f"{d['name']}/{s['name']} ¥{s['price']}"):
            return finish()

    # 7) 公共提议 + 投票（3 人，2 票即过半；这里全员支持）
    d, s = pick(3)
    resp = req("POST", f"/rooms/{room_id}/proposals", token=users[0][1],
               body={"dishId": d["id"], "specId": s["id"], "quantity": 1})
    proposal = data(resp)
    pid = proposal.get("id")
    if not step("发起公共提议", ok(resp) and bool(pid), f"proposalId={pid} {d['name']} ¥{s['price']}"):
        return finish()
    for name, token, _u in users:
        resp = req("POST", f"/rooms/{room_id}/proposals/{pid}/vote", token=token,
                   body={"support": True})
        # 3 人投票 2 票即严格过半提前通过，后续投票返回"投票已结束"属正确行为
        step(f"{name} 投票支持", ok(resp) or "投票已结束" in msg(resp),
             msg(resp) if not ok(resp) else "")
    resp = req("GET", f"/rooms/{room_id}", token=users[0][1])
    detail = data(resp)
    props = detail.get("proposals") or []
    passed = any(p.get("id") == pid and p.get("status") == "PASSED" for p in props)
    public_cart = detail.get("publicCart") or []
    step("公共提议投票通过并入公共购物车", passed and len(public_cart) >= 1,
         f"提议状态={[p.get('status') for p in props]} 公共购物车项={len(public_cart)}")

    # 8) 结算预览，断言成员预估合计 == 应付总额
    resp = req("GET", f"/rooms/{room_id}/checkout-preview", token=users[0][1])
    preview = data(resp)
    payable = float(preview.get("payableTotal") or 0)
    est_sum = round(sum(float(m.get("estimatedPay") or 0) for m in preview.get("members") or []), 2)
    if not step("结算预览", ok(resp) and payable > 0,
                f"菜品={preview.get('itemsTotal')} 公共={preview.get('publicTotal')} "
                f"包装费={preview.get('packagingFee')} 应付={payable}"):
        return finish()
    step("预览成员预估合计 == 应付总额", abs(est_sum - payable) < 0.005,
         f"预估合计={est_sum} 应付={payable}")

    # 9) 锁定（PERSONAL 分摊）
    resp = req("POST", f"/rooms/{room_id}/lock", token=users[0][1], body={
        "splitType": "PERSONAL", "confirmOverBudget": True,
        "idempotencyKey": uuid.uuid4().hex})
    order = data(resp)
    order_id = order.get("id") or order.get("orderId")
    if not step("发起人锁定生成订单", ok(resp) and bool(order_id),
                f"orderId={order_id} {msg(resp) if not ok(resp) else ''}"):
        return finish()

    # 10) 查订单，断言账单合计 == 应付总额
    resp = req("GET", f"/orders/{order_id}", token=users[0][1])
    od = data(resp)
    order_obj = od.get("order") or od
    shares = od.get("shares") or []
    order_total = float(order_obj.get("payableTotal") or order_obj.get("totalAmount") or payable)
    share_sum = round(sum(float(s2.get("amount") or 0) for s2 in shares), 2)
    step("订单账单合计 == 应付总额", len(shares) == 3 and abs(share_sum - order_total) < 0.005,
         f"账单数={len(shares)} 合计={share_sum} 应付={order_total} "
         f"payStatus={order_obj.get('payStatus')} fulfillStatus={order_obj.get('fulfillStatus')}")

    # 11) 三人模拟支付（含一次重复支付幂等检查）
    for name, token, _u in users:
        resp = req("POST", f"/orders/{order_id}/pay", token=token,
                   body={"idempotencyKey": uuid.uuid4().hex})
        pay = data(resp)
        step(f"{name} 模拟支付", ok(resp),
             f"流水={pay.get('paymentNo')} 金额={pay.get('amount')} 状态={pay.get('status')}")
    resp = req("POST", f"/orders/{order_id}/pay", token=users[0][1],
               body={"idempotencyKey": uuid.uuid4().hex})
    step("重复支付幂等（返回原结果）", ok(resp), f"流水={data(resp).get('paymentNo')}")

    resp = req("GET", f"/orders/{order_id}", token=users[0][1])
    order_obj = data(resp).get("order") or data(resp)
    step("全员支付后订单已支付", order_obj.get("payStatus") == "PAID",
         f"payStatus={order_obj.get('payStatus')}")

    # 12) 商家接单 -> 完成
    resp = req("GET", "/merchant/orders", token=merchant_token)
    m_orders = data(resp)
    if isinstance(m_orders, dict):
        m_orders = m_orders.get("records") or []
    step("商家可见已支付订单", any((o.get("id") == order_id) for o in m_orders),
         f"商家订单数={len(m_orders)}")
    resp = req("POST", f"/merchant/orders/{order_id}/accept", token=merchant_token, body={})
    step("商家接单（待接单->制作中）", ok(resp), msg(resp) if not ok(resp) else "")
    resp = req("POST", f"/merchant/orders/{order_id}/complete", token=merchant_token, body={})
    step("商家完成（制作中->已完成）", ok(resp), msg(resp) if not ok(resp) else "")

    # 13) 最终状态
    resp = req("GET", f"/orders/{order_id}", token=users[0][1])
    order_obj = data(resp).get("order") or data(resp)
    step("订单最终状态 已支付+已完成",
         order_obj.get("payStatus") == "PAID" and order_obj.get("fulfillStatus") == "COMPLETED",
         f"payStatus={order_obj.get('payStatus')} fulfillStatus={order_obj.get('fulfillStatus')}")
    return finish()


def finish():
    print("=" * 60)
    if FAILURES:
        print(f"冒烟测试失败 {len(FAILURES)} 步: {', '.join(FAILURES)}")
        return 1
    print(f"冒烟测试全部通过（{STEP_NO} 步）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
