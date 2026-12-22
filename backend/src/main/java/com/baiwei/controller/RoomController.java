package com.baiwei.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.common.*;
import com.baiwei.entity.*;
import com.baiwei.service.CoreService;
import com.baiwei.service.Views;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/rooms")
public class RoomController {
    private final CoreService core;
    private final RateLimiter rateLimiter;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public RoomController(CoreService core, RateLimiter rateLimiter) { this.core = core; this.rateLimiter = rateLimiter; }

    private String newInviteCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            String code = sb.toString();
            Long exist = core.rooms().selectCount(new LambdaQueryWrapper<GroupRoom>().eq(GroupRoom::getInviteCode, code));
            if (exist == null || exist == 0) return code;
        }
        throw BizException.bad("邀请码生成失败，请重试");
    }

    @PostMapping
    @Transactional
    public ApiResponse<Object> create(@RequestBody Map<String, Object> body) {
        SysUser me = core.requireRole("USER");
        String name = Req.requireStr(body, "name", "房间名称");
        if (name.length() > 100) throw BizException.bad("房间名称不能超过100个字符");
        Long merchantId = Req.requireLng(body, "merchantId", "商家");
        Merchant merchant = core.merchants().selectById(merchantId);
        if (merchant == null || !Boolean.TRUE.equals(merchant.getEnabled())) throw BizException.bad("商家不存在");
        if (!Boolean.TRUE.equals(merchant.getOpen())) throw BizException.bad("商家暂停营业，无法创建房间");
        String diningType = Req.requireStr(body, "diningType", "用餐方式");
        if (!Set.of("DINE_IN", "TAKEAWAY").contains(diningType)) throw BizException.bad("用餐方式不正确");
        if (merchant.getDiningTypes() != null && !Arrays.asList(merchant.getDiningTypes().split(",")).contains(diningType))
            throw BizException.bad("该商家不支持所选用餐方式");
        Integer planned = Req.integer(body, "plannedCount");
        if (planned == null || planned < 2 || planned > 8) throw BizException.bad("计划人数须为2-8人");
        BigDecimal budget = Req.decimal(body, "budget");
        if (budget == null || budget.signum() <= 0 || budget.compareTo(new BigDecimal("99999999")) > 0)
            throw BizException.bad("预算必须大于0且不超过99999999");
        LocalDateTime deadline = Req.dateTime(body, "deadline");
        if (deadline == null) throw BizException.bad("拼单截止时间不能为空");
        if (!deadline.isAfter(LocalDateTime.now())) throw BizException.bad("拼单截止时间必须为未来时间");
        GroupRoom room = new GroupRoom();
        room.setName(name); room.setMerchantId(merchantId); room.setOwnerId(me.getId());
        room.setDiningType(diningType); room.setPlannedCount(planned);
        room.setBudget(SplitCalculator.money(budget)); room.setDeadline(deadline);
        room.setInviteCode(newInviteCode()); room.setInviteResetUsed(false); room.setStatus("ORDERING");
        core.rooms().insert(room);
        RoomMember member = new RoomMember();
        member.setRoomId(room.getId()); member.setUserId(me.getId());
        member.setStatus("ACTIVE"); member.setPublicShare(true); member.setJoinTime(LocalDateTime.now());
        core.members().insert(member);
        core.audit(me.getId(), "CREATE_ROOM", "room:" + room.getId(), "SUCCESS");
        return ApiResponse.ok(Views.room(room));
    }

    @GetMapping("/mine")
    public ApiResponse<Object> mine() {
        Long userId = core.currentUserId();
        List<RoomMember> mine = core.members().selectList(new LambdaQueryWrapper<RoomMember>()
                .eq(RoomMember::getUserId, userId).eq(RoomMember::getStatus, "ACTIVE")
                .orderByDesc(RoomMember::getId));
        List<Map<String, Object>> rs = new ArrayList<>();
        for (RoomMember m : mine) {
            GroupRoom room = core.rooms().selectById(m.getRoomId());
            if (room == null) continue;
            core.expireRoomIfNeeded(room);
            Map<String, Object> v = Views.room(room);
            Merchant merchant = core.merchants().selectById(room.getMerchantId());
            v.put("merchantName", merchant == null ? null : merchant.getName());
            v.put("memberCount", core.activeMembers(room.getId()).size());
            v.put("owner", room.getOwnerId().equals(userId));
            OrderMaster o = core.orderOfRoom(room.getId());
            v.put("orderId", o == null ? null : o.getId());
            rs.add(v);
        }
        return ApiResponse.ok(rs);
    }

    @PostMapping("/join")
    @Transactional
    public ApiResponse<Object> join(@RequestBody Map<String, Object> body,
                                    jakarta.servlet.http.HttpServletRequest req) {
        SysUser me = core.requireRole("USER");
        // Invite-code guessing throttle: per user and per IP.
        rateLimiter.check("join:user:" + me.getId(), 20, 600_000L, "加入房间尝试过于频繁，请稍后再试");
        rateLimiter.check("join:ip:" + RateLimiter.clientIp(req), 60, 600_000L, "加入房间尝试过于频繁，请稍后再试");
        String code = Req.requireStr(body, "inviteCode", "邀请码").toUpperCase();
        synchronized (("join-" + code).intern()) {
            return doJoin(me, code);
        }
    }

    private ApiResponse<Object> doJoin(SysUser me, String code) {
        GroupRoom room = core.rooms().selectOne(new LambdaQueryWrapper<GroupRoom>().eq(GroupRoom::getInviteCode, code));
        if (room == null) throw BizException.bad("邀请码无效");
        core.expireRoomIfNeeded(room);
        if (!"ORDERING".equals(room.getStatus())) throw BizException.bad("房间已锁定、取消或过期，无法加入");
        if (room.getDeadline() != null && LocalDateTime.now().isAfter(room.getDeadline()))
            throw BizException.bad("房间已超过拼单截止时间，无法加入");
        RoomMember exist = core.memberRow(room.getId(), me.getId());
        if (exist != null && "ACTIVE".equals(exist.getStatus())) throw BizException.bad("您已在该房间中");
        if (exist != null && "REMOVED".equals(exist.getStatus())) throw BizException.bad("您已被移出该房间，无法重新加入");
        if (core.activeMembers(room.getId()).size() >= 8) throw BizException.bad("房间已满8人，无法加入");
        if (exist != null) {
            exist.setStatus("ACTIVE"); exist.setPublicShare(true);
            exist.setJoinTime(LocalDateTime.now()); exist.setLeaveTime(null);
            core.members().updateById(exist);
        } else {
            RoomMember member = new RoomMember();
            member.setRoomId(room.getId()); member.setUserId(me.getId());
            member.setStatus("ACTIVE"); member.setPublicShare(true); member.setJoinTime(LocalDateTime.now());
            core.members().insert(member);
        }
        core.pusher().push(room.getId(), "MEMBER_CHANGED");
        return ApiResponse.ok(Views.room(room));
    }

    @GetMapping("/{id}")
    public ApiResponse<Object> detail(@PathVariable Long id) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        core.requireMember(id, userId);
        core.expireRoomIfNeeded(room);
        core.settleRoomProposals(id);
        room = core.rooms().selectById(id);
        List<RoomMember> ms = core.activeMembers(id);
        List<CartItem> cart = core.cartOf(id);
        Map<Long, BigDecimal> personal = core.personalTotals(id, cart);
        BigDecimal pub = core.publicTotal(cart);
        BigDecimal used = SplitCalculator.money(
                personal.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).add(pub));
        List<Map<String, Object>> memberViews = new ArrayList<>();
        for (RoomMember m : ms) {
            SysUser u = core.users().selectById(m.getUserId());
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("userId", m.getUserId());
            v.put("username", u == null ? null : u.getUsername());
            v.put("nickname", core.nickname(m.getUserId()));
            v.put("owner", room.getOwnerId().equals(m.getUserId()));
            v.put("joinTime", Req.fmt(m.getJoinTime()));
            // only the personal total is shared, never other members' dish details
            v.put("personalTotal", personal.getOrDefault(m.getUserId(), BigDecimal.ZERO.setScale(2)));
            v.put("hasOrdered", personal.containsKey(m.getUserId()));
            v.put("publicShare", Boolean.TRUE.equals(m.getPublicShare()));
            memberViews.add(v);
        }
        List<Map<String, Object>> myCart = new ArrayList<>();
        List<Map<String, Object>> publicCart = new ArrayList<>();
        for (CartItem c : cart) {
            Map<String, Object> v = Views.cartItem(c, core.dishes().selectById(c.getDishId()),
                    core.specs().selectById(c.getSpecId()));
            if (Boolean.TRUE.equals(c.getPublicItem())) publicCart.add(v);
            else if (userId.equals(c.getOwnerId())) myCart.add(v);
        }
        List<Map<String, Object>> proposalViews = new ArrayList<>();
        for (RoomProposal p : core.proposals().selectList(new LambdaQueryWrapper<RoomProposal>()
                .eq(RoomProposal::getRoomId, id).orderByDesc(RoomProposal::getId))) {
            List<RoomVote> vs = core.votes().selectList(new LambdaQueryWrapper<RoomVote>()
                    .eq(RoomVote::getProposalId, p.getId()));
            int support = (int) vs.stream().filter(v -> Boolean.TRUE.equals(v.getSupport())).count();
            Boolean myVote = vs.stream().filter(v -> v.getUserId().equals(userId))
                    .map(RoomVote::getSupport).findFirst().orElse(null);
            proposalViews.add(Views.proposal(p, core.dishes().selectById(p.getDishId()),
                    core.specs().selectById(p.getSpecId()), core.nickname(p.getProposerId()),
                    core.voterIds(p).size(), support, vs.size() - support, myVote));
        }
        Map<String, Object> budget = new LinkedHashMap<>();
        budget.put("total", SplitCalculator.money(room.getBudget()));
        budget.put("used", used);
        budget.put("remaining", SplitCalculator.money(room.getBudget().subtract(used)));
        budget.put("overBudget", used.compareTo(SplitCalculator.money(room.getBudget())) > 0);
        budget.put("perCapita", room.getBudget()
                .divide(BigDecimal.valueOf(room.getPlannedCount()), 2, RoundingMode.HALF_UP));
        OrderMaster order = core.orderOfRoom(id);
        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, Object> roomView = Views.room(room);
        Merchant merchant = core.merchants().selectById(room.getMerchantId());
        roomView.put("merchantName", merchant == null ? null : merchant.getName());
        data.put("room", roomView);
        data.put("members", memberViews);
        data.put("myCart", myCart);
        data.put("publicCart", publicCart);
        data.put("proposals", proposalViews);
        data.put("budget", budget);
        data.put("orderId", order == null ? null : order.getId());
        return ApiResponse.ok(data);
    }

    private GroupRoom requireOwner(Long roomId, Long userId) {
        GroupRoom room = core.roomOr404(roomId);
        core.requireMember(roomId, userId);
        if (!room.getOwnerId().equals(userId)) throw BizException.forbidden();
        return room;
    }

    @PutMapping("/{id}/settings")
    public ApiResponse<Object> settings(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = core.currentUserId();
        GroupRoom room = requireOwner(id, userId);
        core.requireOrdering(room);
        if (body.containsKey("budget")) {
            BigDecimal budget = Req.decimal(body, "budget");
            if (budget == null || budget.signum() <= 0) throw BizException.bad("预算必须大于0");
            room.setBudget(SplitCalculator.money(budget));
        }
        if (body.containsKey("deadline")) {
            LocalDateTime deadline = Req.dateTime(body, "deadline");
            if (deadline == null || !deadline.isAfter(LocalDateTime.now()))
                throw BizException.bad("拼单截止时间必须为未来时间");
            room.setDeadline(deadline);
        }
        if (body.containsKey("name")) room.setName(Req.requireStr(body, "name", "房间名称"));
        core.rooms().updateById(room);
        core.pusher().push(id, "ROOM_CHANGED");
        return ApiResponse.ok(Views.room(room));
    }

    @PostMapping("/{id}/reset-invite")
    public ApiResponse<Object> resetInvite(@PathVariable Long id) {
        Long userId = core.currentUserId();
        GroupRoom room = requireOwner(id, userId);
        core.requireOrdering(room);
        if (Boolean.TRUE.equals(room.getInviteResetUsed())) throw BizException.bad("邀请码只能重置一次");
        room.setInviteCode(newInviteCode());
        room.setInviteResetUsed(true);
        core.rooms().updateById(room);
        core.pusher().push(id, "ROOM_CHANGED");
        return ApiResponse.ok(Views.room(room));
    }

    @PostMapping("/{id}/leave")
    @Transactional
    public ApiResponse<Object> leave(@PathVariable Long id) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        RoomMember me = core.requireMember(id, userId);
        core.requireOrdering(room);
        if (room.getOwnerId().equals(userId)) {
            if (core.activeMembers(id).size() <= 1) {
                room.setStatus("CANCELLED");
                core.rooms().updateById(room);
                core.invalidateMemberData(id, userId);
                me.setStatus("LEFT"); me.setLeaveTime(LocalDateTime.now());
                core.members().updateById(me);
                core.pusher().push(id, "ROOM_CHANGED");
                return ApiResponse.ok(Views.room(room));
            }
            throw BizException.bad("发起人须先转交发起人权限后才能退出");
        }
        core.invalidateMemberData(id, userId);
        me.setStatus("LEFT"); me.setLeaveTime(LocalDateTime.now());
        core.members().updateById(me);
        core.pusher().push(id, "MEMBER_CHANGED");
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/remove-member")
    @Transactional
    public ApiResponse<Object> removeMember(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = core.currentUserId();
        GroupRoom room = requireOwner(id, userId);
        core.requireOrdering(room);
        Long targetId = Req.requireLng(body, "userId", "成员");
        if (targetId.equals(userId)) throw BizException.bad("不能移除自己");
        RoomMember target = core.memberRow(id, targetId);
        if (target == null || !"ACTIVE".equals(target.getStatus())) throw BizException.bad("该成员不在房间中");
        core.invalidateMemberData(id, targetId);
        target.setStatus("REMOVED"); target.setLeaveTime(LocalDateTime.now());
        core.members().updateById(target);
        core.notify(targetId, "REMOVED_FROM_ROOM", "已被移出房间", "您已被发起人移出房间「" + room.getName() + "」");
        core.audit(userId, "REMOVE_MEMBER", "room:" + id + ",user:" + targetId, "SUCCESS");
        core.pusher().push(id, "MEMBER_CHANGED");
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/transfer-owner")
    public ApiResponse<Object> transferOwner(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = core.currentUserId();
        GroupRoom room = requireOwner(id, userId);
        core.requireOrdering(room);
        Long targetId = Req.requireLng(body, "userId", "成员");
        RoomMember target = core.memberRow(id, targetId);
        if (target == null || !"ACTIVE".equals(target.getStatus())) throw BizException.bad("只能转交给房间内的成员");
        room.setOwnerId(targetId);
        core.rooms().updateById(room);
        core.notify(targetId, "OWNER_TRANSFERRED", "成为房间发起人", "您已成为房间「" + room.getName() + "」的发起人");
        core.pusher().push(id, "MEMBER_CHANGED");
        return ApiResponse.ok(Views.room(room));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<Object> cancel(@PathVariable Long id) {
        Long userId = core.currentUserId();
        GroupRoom room = requireOwner(id, userId);
        core.requireOrdering(room);
        room.setStatus("CANCELLED");
        core.rooms().updateById(room);
        core.audit(userId, "CANCEL_ROOM", "room:" + id, "SUCCESS");
        core.pusher().push(id, "ROOM_CHANGED");
        return ApiResponse.ok(Views.room(room));
    }

    @PostMapping("/{id}/public-share")
    public ApiResponse<Object> publicShare(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        RoomMember me = core.requireMember(id, userId);
        core.requireOrdering(room);
        Boolean participate = Req.bool(body, "participate");
        if (participate == null) throw BizException.bad("participate不能为空");
        me.setPublicShare(participate);
        core.members().updateById(me);
        core.pusher().push(id, "MEMBER_CHANGED");
        return ApiResponse.ok(Map.of("participate", participate));
    }

    // ---------- personal cart ----------
    private DishSpec validateDishSpec(GroupRoom room, Long dishId, Long specId) {
        Dish dish = core.dishes().selectById(dishId);
        if (dish == null || !dish.getMerchantId().equals(room.getMerchantId()))
            throw BizException.bad("菜品不存在或不属于当前商家");
        if (!Boolean.TRUE.equals(dish.getOnSale())) throw BizException.bad("菜品「" + dish.getName() + "」已下架");
        DishSpec spec = core.specs().selectById(specId);
        if (spec == null || !spec.getDishId().equals(dishId)) throw BizException.bad("菜品规格不存在");
        return spec;
    }

    @PostMapping("/{id}/cart/items")
    public ApiResponse<Object> addCartItem(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        synchronized (("room-lock-" + id).intern()) {
            return doAddCartItem(id, body);
        }
    }

    private ApiResponse<Object> doAddCartItem(Long id, Map<String, Object> body) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        core.requireMember(id, userId);
        core.requireOrdering(room);
        Long dishId = Req.requireLng(body, "dishId", "菜品");
        Long specId = Req.requireLng(body, "specId", "规格");
        Integer quantity = Req.integer(body, "quantity");
        int qty = quantity == null ? 1 : quantity;
        if (qty < 1 || qty > 99) throw BizException.bad("数量须为1-99");
        DishSpec spec = validateDishSpec(room, dishId, specId);
        CartItem exist = core.cartItems().selectOne(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getRoomId, id).eq(CartItem::getOwnerId, userId)
                .eq(CartItem::getPublicItem, false)
                .eq(CartItem::getDishId, dishId).eq(CartItem::getSpecId, specId));
        CartItem item;
        if (exist != null) {
            exist.setQuantity(Math.min(99, exist.getQuantity() + qty));
            if (body.containsKey("remark")) exist.setRemark(Req.str(body, "remark"));
            exist.setVersion((exist.getVersion() == null ? 1 : exist.getVersion()) + 1);
            core.cartItems().updateById(exist);
            item = exist;
        } else {
            item = new CartItem();
            item.setRoomId(id); item.setOwnerId(userId); item.setPublicItem(false);
            item.setDishId(dishId); item.setSpecId(specId); item.setQuantity(qty);
            item.setRemark(Req.str(body, "remark"));
            item.setAddPrice(spec.getPrice()); item.setVersion(1);
            core.cartItems().insert(item);
        }
        core.pusher().push(id, "CART_CHANGED");
        return ApiResponse.ok(Views.cartItem(item, core.dishes().selectById(dishId), spec));
    }

    private CartItem ownCartItem(Long roomId, Long itemId, Long userId) {
        CartItem item = core.cartItems().selectById(itemId);
        if (item == null || !item.getRoomId().equals(roomId)) throw BizException.notFound("购物车项目不存在");
        if (Boolean.TRUE.equals(item.getPublicItem()) || !userId.equals(item.getOwnerId()))
            throw BizException.forbidden();
        return item;
    }

    @PutMapping("/{id}/cart/items/{itemId}")
    public ApiResponse<Object> updateCartItem(@PathVariable Long id, @PathVariable Long itemId,
                                              @RequestBody Map<String, Object> body) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        core.requireMember(id, userId);
        core.requireOrdering(room);
        CartItem item = ownCartItem(id, itemId, userId);
        Integer version = Req.integer(body, "version");
        if (version == null) throw BizException.bad("缺少版本号，请刷新后重试");
        Integer quantity = Req.integer(body, "quantity");
        if (quantity != null && (quantity < 1 || quantity > 99)) throw BizException.bad("数量须为1-99");
        String remark = body.containsKey("remark") ? Req.str(body, "remark") : item.getRemark();
        if (remark != null && remark.length() > 200) throw BizException.bad("备注不能超过200个字符");
        int newQty = quantity == null ? item.getQuantity() : quantity;
        // Atomic optimistic lock: only the request carrying the current version wins.
        int updated = core.cartItems().update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<CartItem>()
                        .eq("id", itemId).eq("version", version)
                        .set("quantity", newQty).set("remark", remark)
                        .setSql("version = version + 1"));
        if (updated == 0) throw BizException.conflict("数据已更新，请刷新后重试");
        item = core.cartItems().selectById(itemId);
        core.pusher().push(id, "CART_CHANGED");
        return ApiResponse.ok(Views.cartItem(item, core.dishes().selectById(item.getDishId()),
                core.specs().selectById(item.getSpecId())));
    }

    @DeleteMapping("/{id}/cart/items/{itemId}")
    public ApiResponse<Object> deleteCartItem(@PathVariable Long id, @PathVariable Long itemId,
                                              @RequestParam(required = false) Integer version) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        core.requireMember(id, userId);
        core.requireOrdering(room);
        CartItem item = ownCartItem(id, itemId, userId);
        if (version != null && !version.equals(item.getVersion()))
            throw BizException.conflict("数据已更新，请刷新后重试");
        core.cartItems().deleteById(itemId);
        core.pusher().push(id, "CART_CHANGED");
        return ApiResponse.ok();
    }

    /** Room owner can remove a public dish (e.g. it went off-sale and blocks checkout). */
    @DeleteMapping("/{id}/cart/public-items/{itemId}")
    public ApiResponse<Object> deletePublicCartItem(@PathVariable Long id, @PathVariable Long itemId) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        core.requireMember(id, userId);
        core.requireOrdering(room);
        if (!room.getOwnerId().equals(userId)) throw BizException.forbidden();
        CartItem item = core.cartItems().selectById(itemId);
        if (item == null || !item.getRoomId().equals(id) || !Boolean.TRUE.equals(item.getPublicItem()))
            throw BizException.notFound("公共菜品不存在");
        core.cartItems().deleteById(itemId);
        core.pusher().push(id, "CART_CHANGED");
        return ApiResponse.ok();
    }

    // ---------- public proposals / voting ----------
    @PostMapping("/{id}/proposals")
    public ApiResponse<Object> createProposal(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        core.requireMember(id, userId);
        core.requireOrdering(room);
        Long dishId = Req.requireLng(body, "dishId", "菜品");
        Long specId = Req.requireLng(body, "specId", "规格");
        Integer quantity = Req.integer(body, "quantity");
        int qty = quantity == null ? 1 : quantity;
        if (qty < 1 || qty > 99) throw BizException.bad("数量须为1-99");
        validateDishSpec(room, dishId, specId);
        List<RoomMember> ms = core.activeMembers(id);
        RoomProposal p = new RoomProposal();
        p.setRoomId(id); p.setProposerId(userId); p.setDishId(dishId); p.setSpecId(specId);
        p.setQuantity(qty); p.setStatus("VOTING");
        p.setDeadline(LocalDateTime.now().plusMinutes(5));
        // fixed voter set = active members at proposal creation time
        p.setVoterIds(ms.stream().map(m -> String.valueOf(m.getUserId())).collect(Collectors.joining(",")));
        core.proposals().insert(p);
        core.pusher().push(id, "PROPOSAL_CHANGED");
        return ApiResponse.ok(Views.proposal(p, core.dishes().selectById(dishId), core.specs().selectById(specId),
                core.nickname(userId), ms.size(), 0, 0, null));
    }

    @PostMapping("/{id}/proposals/{pid}/vote")
    @Transactional
    public ApiResponse<Object> vote(@PathVariable Long id, @PathVariable Long pid,
                                    @RequestBody Map<String, Object> body) {
        synchronized (("vote-" + pid).intern()) {
            return doVote(id, pid, body);
        }
    }

    private ApiResponse<Object> doVote(Long id, Long pid, Map<String, Object> body) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        core.requireMember(id, userId);
        core.requireOrdering(room);
        RoomProposal p = core.proposals().selectById(pid);
        if (p == null || !p.getRoomId().equals(id)) throw BizException.notFound("提议不存在");
        core.settleProposal(p);
        p = core.proposals().selectById(pid);
        if (!"VOTING".equals(p.getStatus())) throw BizException.bad("投票已结束");
        if (!core.voterIds(p).contains(userId)) throw BizException.forbidden();
        Object supportRaw = body.get("support");
        if (supportRaw == null) {
            core.votes().delete(new LambdaQueryWrapper<RoomVote>()
                    .eq(RoomVote::getProposalId, pid).eq(RoomVote::getUserId, userId));
        } else {
            boolean support = Boolean.TRUE.equals(Req.bool(body, "support"));
            RoomVote exist = core.votes().selectOne(new LambdaQueryWrapper<RoomVote>()
                    .eq(RoomVote::getProposalId, pid).eq(RoomVote::getUserId, userId));
            if (exist != null) {
                exist.setSupport(support);
                core.votes().updateById(exist);
            } else {
                RoomVote v = new RoomVote();
                v.setProposalId(pid); v.setUserId(userId); v.setSupport(support);
                core.votes().insert(v);
            }
        }
        core.settleProposal(core.proposals().selectById(pid));
        core.pusher().push(id, "VOTE_CHANGED");
        RoomProposal fresh = core.proposals().selectById(pid);
        List<RoomVote> vs = core.votes().selectList(new LambdaQueryWrapper<RoomVote>().eq(RoomVote::getProposalId, pid));
        int support = (int) vs.stream().filter(v -> Boolean.TRUE.equals(v.getSupport())).count();
        Boolean myVote = vs.stream().filter(v -> v.getUserId().equals(userId))
                .map(RoomVote::getSupport).findFirst().orElse(null);
        return ApiResponse.ok(Views.proposal(fresh, core.dishes().selectById(fresh.getDishId()),
                core.specs().selectById(fresh.getSpecId()), core.nickname(fresh.getProposerId()),
                core.voterIds(fresh).size(), support, vs.size() - support, myVote));
    }

    // ---------- checkout / lock ----------
    @GetMapping("/{id}/checkout-preview")
    public ApiResponse<Object> checkoutPreview(@PathVariable Long id) {
        Long userId = core.currentUserId();
        GroupRoom room = core.roomOr404(id);
        core.requireMember(id, userId);
        core.settleRoomProposals(id);
        CoreService.Checkout co = core.computeCheckout(room);
        Map<Long, SplitCalculator.Result> byUser = new HashMap<>();
        for (SplitCalculator.Result r : co.personalResults()) byUser.put(r.userId(), r);
        // packaging share per member (for display): estimatedPay - personal - publicShare
        List<Map<String, Object>> memberViews = new ArrayList<>();
        for (RoomMember m : co.members()) {
            SplitCalculator.Result r = byUser.get(m.getUserId());
            BigDecimal personal = co.personalTotals().getOrDefault(m.getUserId(), BigDecimal.ZERO.setScale(2));
            BigDecimal estimated = r == null ? personal : r.amount();
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("userId", m.getUserId());
            v.put("nickname", core.nickname(m.getUserId()));
            v.put("personalTotal", personal);
            v.put("publicShare", Boolean.TRUE.equals(m.getPublicShare()));
            v.put("estimatedPay", estimated);
            memberViews.add(v);
        }
        // fill publicShareAmount / packagingShare via a second calculator pass
        fillShareBreakdown(co, memberViews);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("itemsTotal", co.itemsTotal());
        data.put("publicTotal", co.publicTotal());
        data.put("packagingFee", co.packagingFee());
        data.put("discount", co.discount());
        data.put("payableTotal", co.payableTotal());
        data.put("budget", SplitCalculator.money(room.getBudget()));
        data.put("overBudget", co.overBudget());
        data.put("priceChanges", co.priceChanges());
        data.put("members", memberViews);
        return ApiResponse.ok(data);
    }

    private void fillShareBreakdown(CoreService.Checkout co, List<Map<String, Object>> memberViews) {
        // public-only and packaging-only allocations using the same calculator
        List<SplitCalculator.Member> sm = new ArrayList<>();
        Set<Long> participants = new HashSet<>();
        for (int i = 0; i < co.members().size(); i++) {
            RoomMember m = co.members().get(i);
            sm.add(new SplitCalculator.Member(m.getUserId(),
                    co.personalTotals().getOrDefault(m.getUserId(), BigDecimal.ZERO), i));
            if (Boolean.TRUE.equals(m.getPublicShare())) participants.add(m.getUserId());
        }
        Map<Long, BigDecimal> publicAmt = new HashMap<>();
        Map<Long, BigDecimal> packagingAmt = new HashMap<>();
        try {
            for (SplitCalculator.Result r : SplitCalculator.personal(sm, co.publicTotal(), participants,
                    BigDecimal.ZERO, BigDecimal.ZERO))
                publicAmt.put(r.userId(), SplitCalculator.money(r.amount()
                        .subtract(co.personalTotals().getOrDefault(r.userId(), BigDecimal.ZERO))));
        } catch (IllegalArgumentException ignored) { }
        try {
            for (SplitCalculator.Result r : SplitCalculator.personal(sm, BigDecimal.ZERO, participants,
                    co.packagingFee(), BigDecimal.ZERO))
                packagingAmt.put(r.userId(), SplitCalculator.money(r.amount()
                        .subtract(co.personalTotals().getOrDefault(r.userId(), BigDecimal.ZERO))));
        } catch (IllegalArgumentException ignored) { }
        for (Map<String, Object> v : memberViews) {
            Long uid = (Long) v.get("userId");
            v.put("publicShareAmount", publicAmt.getOrDefault(uid, BigDecimal.ZERO.setScale(2)));
            v.put("packagingShare", packagingAmt.getOrDefault(uid, BigDecimal.ZERO.setScale(2)));
        }
    }

    @PostMapping("/{id}/lock")
    @SuppressWarnings("unchecked")
    public ApiResponse<Object> lock(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        Long userId = core.currentUserId();
        if (body == null) body = Map.of();
        String splitType = Req.str(body, "splitType");
        boolean confirm = Boolean.TRUE.equals(Req.bool(body, "confirmOverBudget"));
        Map<Long, BigDecimal> custom = null;
        Object raw = body.get("customAmounts");
        if (raw instanceof List<?> list) {
            custom = new HashMap<>();
            for (Object o : list) {
                if (o instanceof Map) {
                    Map<String, Object> cm = (Map<String, Object>) o;
                    Long uid = Req.lng(cm, "userId");
                    BigDecimal amount = Req.decimal(cm, "amount");
                    if (uid != null && amount != null) custom.put(uid, amount);
                }
            }
        } else if (raw instanceof Map<?, ?> map) {
            custom = new HashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet())
                custom.put(Long.valueOf(String.valueOf(e.getKey())), new BigDecimal(String.valueOf(e.getValue())));
        }
        try {
            OrderMaster order = core.lockRoom(id, userId, splitType, confirm, custom, Req.str(body, "idempotencyKey"));
            return ApiResponse.ok(orderData(order, userId));
        } catch (DataIntegrityViolationException e) {
            // concurrent duplicate hit the room_id unique constraint: return the existing order
            OrderMaster existing = core.orderOfRoom(id);
            if (existing != null) return ApiResponse.ok(orderData(existing, userId));
            throw BizException.bad("结算失败，请重试");
        }
    }

    public Map<String, Object> orderData(OrderMaster o, Long viewerId) {
        core.checkOrderTimeouts(o);
        o = core.orders().selectById(o.getId());
        SysUser viewer = core.users().selectById(viewerId);
        boolean seeAll = o.getOwnerId().equals(viewerId)
                || (viewer != null && "ADMIN".equals(viewer.getRole()));
        List<Map<String, Object>> items = new ArrayList<>();
        for (OrderItem i : core.orderItems().selectList(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getOrderId, o.getId()).orderByAsc(OrderItem::getId))) {
            // Privacy: members only see their own + public dishes, consistent
            // with the ordering phase (others' personal dishes stay hidden).
            if (!seeAll && i.getOwnerId() != null && !i.getOwnerId().equals(viewerId)) continue;
            Map<String, Object> v = Views.orderItem(i);
            v.put("ownerName", i.getOwnerId() == null ? "公共菜品" : core.nickname(i.getOwnerId()));
            items.add(v);
        }
        List<Map<String, Object>> shareViews = new ArrayList<>();
        Map<String, Object> myShare = null;
        // All order members see every share's amount/status/payer so anyone
        // can pay for an unpaid member (代付); personal dish details above
        // stay private to their owner.
        for (OrderShare s : core.sharesOf(o.getId())) {
            Map<String, Object> v = Views.share(s, core.nickname(s.getUserId()),
                    s.getPayerId() == null ? null : core.nickname(s.getPayerId()));
            shareViews.add(v);
            if (s.getUserId().equals(viewerId)) myShare = v;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, Object> orderView = Views.order(o);
        Merchant merchant = core.merchants().selectById(o.getMerchantId());
        orderView.put("merchantName", merchant == null ? null : merchant.getName());
        data.put("order", orderView);
        data.put("items", items);
        data.put("shares", shareViews);
        data.put("myShare", myShare);
        // flat fields for convenience
        data.put("id", o.getId());
        data.put("orderNo", o.getOrderNo());
        data.put("payStatus", o.getPayStatus());
        data.put("fulfillStatus", o.getFulfillStatus());
        data.put("totalAmount", SplitCalculator.money(o.getTotalAmount()));
        return data;
    }
}
