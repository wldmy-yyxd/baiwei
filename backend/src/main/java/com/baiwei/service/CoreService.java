package com.baiwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.common.BizException;
import com.baiwei.common.PureLogic;
import com.baiwei.common.SplitCalculator;
import com.baiwei.entity.*;
import com.baiwei.mapper.*;
import com.baiwei.ws.RoomEventPusher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Core domain logic shared by controllers: membership checks, cart totals,
 * proposal settlement, checkout/lock (order generation), payment, closing.
 * Note: no Cart container table - cart_item.owner_id + public_item separate
 * personal and public carts.
 */
@Service
public class CoreService {
    public final SysUserMapper users;
    public final MerchantMapper merchants;
    public final DishCategoryMapper categories;
    public final DishMapper dishes;
    public final DishSpecMapper specs;
    public final GroupRoomMapper rooms;
    public final RoomMemberMapper members;
    public final CartItemMapper cartItems;
    public final RoomProposalMapper proposals;
    public final RoomVoteMapper votes;
    public final OrderMasterMapper orders;
    public final OrderItemMapper orderItems;
    public final OrderShareMapper shares;
    public final PaymentRecordMapper payments;
    public final AfterSaleMapper afterSales;
    public final AiMessageMapper aiMessages;
    public final NotificationMapper notifications;
    public final AnnouncementMapper announcements;
    public final HelpDocumentMapper helpDocs;
    public final AuditLogMapper auditLogs;
    public final RoomEventPusher pusher;
    private final TransactionTemplate tx;
    public final long payTimeoutMinutes;
    public final long acceptTimeoutMinutes;

    public CoreService(SysUserMapper users, MerchantMapper merchants, DishCategoryMapper categories,
                       DishMapper dishes, DishSpecMapper specs, GroupRoomMapper rooms, RoomMemberMapper members,
                       CartItemMapper cartItems, RoomProposalMapper proposals, RoomVoteMapper votes,
                       OrderMasterMapper orders, OrderItemMapper orderItems, OrderShareMapper shares,
                       PaymentRecordMapper payments, AfterSaleMapper afterSales, AiMessageMapper aiMessages,
                       NotificationMapper notifications, AnnouncementMapper announcements, HelpDocumentMapper helpDocs,
                       AuditLogMapper auditLogs, RoomEventPusher pusher, PlatformTransactionManager txManager,
                       @Value("${baiwei.order.pay-timeout-minutes:15}") long payTimeoutMinutes,
                       @Value("${baiwei.order.accept-timeout-minutes:10}") long acceptTimeoutMinutes) {
        this.users = users; this.merchants = merchants; this.categories = categories; this.dishes = dishes;
        this.specs = specs; this.rooms = rooms; this.members = members; this.cartItems = cartItems;
        this.proposals = proposals; this.votes = votes; this.orders = orders; this.orderItems = orderItems;
        this.shares = shares; this.payments = payments; this.afterSales = afterSales; this.aiMessages = aiMessages;
        this.notifications = notifications; this.announcements = announcements; this.helpDocs = helpDocs;
        this.auditLogs = auditLogs; this.pusher = pusher; this.tx = new TransactionTemplate(txManager);
        this.payTimeoutMinutes = payTimeoutMinutes; this.acceptTimeoutMinutes = acceptTimeoutMinutes;
    }


    // Accessors: external callers must not read fields through the AOP proxy (fields are null on the proxy).
    public SysUserMapper users() { return this.users; }
    public MerchantMapper merchants() { return this.merchants; }
    public DishCategoryMapper categories() { return this.categories; }
    public DishMapper dishes() { return this.dishes; }
    public DishSpecMapper specs() { return this.specs; }
    public GroupRoomMapper rooms() { return this.rooms; }
    public RoomMemberMapper members() { return this.members; }
    public CartItemMapper cartItems() { return this.cartItems; }
    public RoomProposalMapper proposals() { return this.proposals; }
    public RoomVoteMapper votes() { return this.votes; }
    public OrderMasterMapper orders() { return this.orders; }
    public OrderItemMapper orderItems() { return this.orderItems; }
    public OrderShareMapper shares() { return this.shares; }
    public PaymentRecordMapper payments() { return this.payments; }
    public AfterSaleMapper afterSales() { return this.afterSales; }
    public AiMessageMapper aiMessages() { return this.aiMessages; }
    public NotificationMapper notifications() { return this.notifications; }
    public AnnouncementMapper announcements() { return this.announcements; }
    public HelpDocumentMapper helpDocs() { return this.helpDocs; }
    public AuditLogMapper auditLogs() { return this.auditLogs; }
    public RoomEventPusher pusher() { return this.pusher; }

    // ---------- identity / permission ----------
    public Long currentUserId() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !(a.getPrincipal() instanceof Long id)) throw BizException.unauthorized("未登录或登录已过期");
        return id;
    }
    public SysUser currentUser() {
        SysUser u = users.selectById(currentUserId());
        if (u == null || !Boolean.TRUE.equals(u.getEnabled())) throw BizException.unauthorized("账号不可用");
        return u;
    }
    public SysUser requireRole(String... roles) {
        SysUser u = currentUser();
        for (String r : roles) if (r.equals(u.getRole())) return u;
        throw BizException.forbidden();
    }
    public Merchant myMerchant() {
        SysUser u = requireRole("MERCHANT");
        Merchant m = merchants.selectOne(new LambdaQueryWrapper<Merchant>().eq(Merchant::getOwnerUserId, u.getId()));
        if (m == null) throw BizException.forbidden();
        if (!Boolean.TRUE.equals(m.getEnabled())) throw new BizException(403, "商家已被管理员停用");
        return m;
    }
    public String nickname(Long userId) {
        if (userId == null) return null;
        SysUser u = users.selectById(userId);
        return u == null ? null : (u.getNickname() == null || u.getNickname().isBlank() ? u.getUsername() : u.getNickname());
    }

    public void notify(Long userId, String type, String title, String content) {
        if (userId == null) return;
        Notification n = new Notification();
        n.setUserId(userId); n.setType(type); n.setTitle(title); n.setContent(content); n.setReadFlag(false);
        notifications.insert(n);
    }
    public void audit(Long userId, String action, String resource, String result) {
        AuditLog a = new AuditLog();
        a.setUserId(userId); a.setAction(action); a.setResource(resource); a.setResult(result);
        auditLogs.insert(a);
    }
    public void pushAfterCommit(Long roomId, String type) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { pusher.push(roomId, type); }
            });
        } else pusher.push(roomId, type);
    }

    // ---------- rooms / members ----------
    public GroupRoom roomOr404(Long roomId) {
        GroupRoom r = rooms.selectById(roomId);
        if (r == null) throw BizException.notFound("房间不存在");
        return r;
    }
    public List<RoomMember> activeMembers(Long roomId) {
        return members.selectList(new LambdaQueryWrapper<RoomMember>()
                .eq(RoomMember::getRoomId, roomId).eq(RoomMember::getStatus, "ACTIVE")
                .orderByAsc(RoomMember::getJoinTime).orderByAsc(RoomMember::getId));
    }
    public RoomMember memberRow(Long roomId, Long userId) {
        return members.selectOne(new LambdaQueryWrapper<RoomMember>()
                .eq(RoomMember::getRoomId, roomId).eq(RoomMember::getUserId, userId));
    }
    public RoomMember requireMember(Long roomId, Long userId) {
        RoomMember m = memberRow(roomId, userId);
        if (m == null || !"ACTIVE".equals(m.getStatus())) throw BizException.forbidden();
        return m;
    }
    public void expireRoomIfNeeded(GroupRoom room) {
        if ("ORDERING".equals(room.getStatus()) && room.getDeadline() != null
                && LocalDateTime.now().isAfter(room.getDeadline())) {
            room.setStatus("EXPIRED");
            rooms.updateById(room);
            pusher.push(room.getId(), "ROOM_CHANGED");
        }
    }
    public void requireOrdering(GroupRoom room) {
        expireRoomIfNeeded(room);
        if (!"ORDERING".equals(room.getStatus()))
            throw BizException.bad("房间当前状态不允许此操作（" + room.getStatus() + "）");
    }

    // ---------- cart totals ----------
    public List<CartItem> cartOf(Long roomId) {
        return cartItems.selectList(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getRoomId, roomId).orderByAsc(CartItem::getId));
    }
    public BigDecimal currentPrice(CartItem c) {
        DishSpec s = specs.selectById(c.getSpecId());
        return s == null ? SplitCalculator.money(c.getAddPrice()) : SplitCalculator.money(s.getPrice());
    }
    public Map<Long, BigDecimal> personalTotals(Long roomId, List<CartItem> cart) {
        Map<Long, BigDecimal> totals = new HashMap<>();
        for (CartItem c : cart) {
            if (Boolean.TRUE.equals(c.getPublicItem()) || c.getOwnerId() == null) continue;
            totals.merge(c.getOwnerId(),
                    currentPrice(c).multiply(BigDecimal.valueOf(c.getQuantity())), BigDecimal::add);
        }
        totals.replaceAll((k, v) -> SplitCalculator.money(v));
        return totals;
    }
    public BigDecimal publicTotal(List<CartItem> cart) {
        BigDecimal sum = BigDecimal.ZERO;
        for (CartItem c : cart) if (Boolean.TRUE.equals(c.getPublicItem()))
            sum = sum.add(currentPrice(c).multiply(BigDecimal.valueOf(c.getQuantity())));
        return SplitCalculator.money(sum);
    }

    public record Checkout(BigDecimal itemsTotal, BigDecimal publicTotal, BigDecimal packagingFee,
                           BigDecimal discount, BigDecimal payableTotal, boolean overBudget,
                           Map<Long, BigDecimal> personalTotals,
                           List<SplitCalculator.Result> personalResults,
                           List<Map<String, Object>> priceChanges,
                           List<RoomMember> members, List<CartItem> cart) {}

    public Checkout computeCheckout(GroupRoom room) {
        List<RoomMember> ms = activeMembers(room.getId());
        List<CartItem> cart = cartOf(room.getId());
        Map<Long, BigDecimal> personal = personalTotals(room.getId(), cart);
        BigDecimal pub = publicTotal(cart);
        Merchant merchant = merchants.selectById(room.getMerchantId());
        BigDecimal packaging = merchant == null ? BigDecimal.ZERO : SplitCalculator.money(merchant.getPackagingFee());
        BigDecimal items = SplitCalculator.money(personal.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).add(pub));
        BigDecimal payable = SplitCalculator.money(items.add(packaging));
        List<SplitCalculator.Member> sm = new ArrayList<>();
        Set<Long> participants = new HashSet<>();
        for (int i = 0; i < ms.size(); i++) {
            RoomMember m = ms.get(i);
            sm.add(new SplitCalculator.Member(m.getUserId(),
                    personal.getOrDefault(m.getUserId(), BigDecimal.ZERO), i));
            if (Boolean.TRUE.equals(m.getPublicShare())) participants.add(m.getUserId());
        }
        List<SplitCalculator.Result> results;
        try {
            results = ms.isEmpty() ? List.of()
                    : SplitCalculator.personal(sm, pub, participants, packaging, BigDecimal.ZERO);
        } catch (IllegalArgumentException e) {
            results = List.of();
        }
        List<Map<String, Object>> changes = new ArrayList<>();
        for (CartItem c : cart) {
            BigDecimal now = currentPrice(c);
            if (now.compareTo(SplitCalculator.money(c.getAddPrice())) != 0) {
                Dish d = dishes.selectById(c.getDishId());
                Map<String, Object> ch = new LinkedHashMap<>();
                ch.put("dishId", c.getDishId());
                ch.put("dishName", d == null ? null : d.getName());
                ch.put("oldPrice", SplitCalculator.money(c.getAddPrice()));
                ch.put("newPrice", now);
                changes.add(ch);
            }
        }
        boolean over = payable.compareTo(SplitCalculator.money(room.getBudget())) > 0;
        return new Checkout(items, pub, packaging, BigDecimal.ZERO.setScale(2), payable, over,
                personal, results, changes, ms, cart);
    }

    // ---------- proposals / voting ----------
    public List<Long> voterIds(RoomProposal p) {
        if (p.getVoterIds() == null || p.getVoterIds().isBlank()) return new ArrayList<>();
        return Arrays.stream(p.getVoterIds().split(",")).map(s -> Long.valueOf(s.trim()))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    /** Settle a proposal if decided or past deadline. Returns true if settled now. */
    @Transactional
    public boolean settleProposal(RoomProposal p) {
        if (!"VOTING".equals(p.getStatus())) return false;
        List<Long> voters = voterIds(p);
        List<RoomVote> vs = votes.selectList(new LambdaQueryWrapper<RoomVote>().eq(RoomVote::getProposalId, p.getId()));
        int support = (int) vs.stream().filter(v -> Boolean.TRUE.equals(v.getSupport())).count();
        int oppose = vs.size() - support;
        String decided = PureLogic.voteDecided(support, oppose, voters.size());
        boolean expired = p.getDeadline() != null && LocalDateTime.now().isAfter(p.getDeadline());
        String finalStatus = decided != null ? decided
                : expired ? (PureLogic.votePassed(support, voters.size()) ? "PASSED" : "REJECTED") : null;
        if (finalStatus == null) return false;
        GroupRoom room = rooms.selectById(p.getRoomId());
        if (room == null || !"ORDERING".equals(room.getStatus())) finalStatus = "REJECTED";
        // CAS claim: only the caller that flips VOTING -> final adds to the cart,
        // so concurrent settlers cannot duplicate the public dish.
        int claimed = proposals.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<RoomProposal>()
                        .eq("id", p.getId()).eq("status", "VOTING").set("status", finalStatus));
        if (claimed == 0) return false;
        p.setStatus(finalStatus);
        if ("PASSED".equals(finalStatus)) {
            CartItem exist = cartItems.selectOne(new LambdaQueryWrapper<CartItem>()
                    .eq(CartItem::getRoomId, p.getRoomId()).eq(CartItem::getPublicItem, true)
                    .eq(CartItem::getDishId, p.getDishId()).eq(CartItem::getSpecId, p.getSpecId()));
            DishSpec spec = specs.selectById(p.getSpecId());
            if (exist != null) {
                exist.setQuantity(Math.min(99, exist.getQuantity() + p.getQuantity()));
                exist.setVersion((exist.getVersion() == null ? 1 : exist.getVersion()) + 1);
                cartItems.updateById(exist);
            } else {
                CartItem c = new CartItem();
                c.setRoomId(p.getRoomId()); c.setOwnerId(null); c.setPublicItem(true);
                c.setDishId(p.getDishId()); c.setSpecId(p.getSpecId()); c.setQuantity(p.getQuantity());
                c.setAddPrice(spec == null ? BigDecimal.ZERO : spec.getPrice()); c.setVersion(1);
                cartItems.insert(c);
            }
        }
        pushAfterCommit(p.getRoomId(), "PROPOSAL_CHANGED");
        return true;
    }

    public void settleRoomProposals(Long roomId) {
        List<RoomProposal> ps = proposals.selectList(new LambdaQueryWrapper<RoomProposal>()
                .eq(RoomProposal::getRoomId, roomId).eq(RoomProposal::getStatus, "VOTING"));
        for (RoomProposal p : ps) settleProposal(p);
    }

    /** Leaving/removed member: personal cart and votes become invalid. */
    @Transactional
    public void invalidateMemberData(Long roomId, Long userId) {
        cartItems.delete(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getRoomId, roomId).eq(CartItem::getOwnerId, userId)
                .eq(CartItem::getPublicItem, false));
        List<RoomProposal> ps = proposals.selectList(new LambdaQueryWrapper<RoomProposal>()
                .eq(RoomProposal::getRoomId, roomId).eq(RoomProposal::getStatus, "VOTING"));
        for (RoomProposal p : ps) {
            votes.delete(new LambdaQueryWrapper<RoomVote>()
                    .eq(RoomVote::getProposalId, p.getId()).eq(RoomVote::getUserId, userId));
            List<Long> voters = voterIds(p);
            if (voters.remove(userId)) {
                p.setVoterIds(voters.stream().map(String::valueOf).collect(Collectors.joining(",")));
                proposals.updateById(p);
            }
            settleProposal(p);
        }
    }

    // ---------- lock / order generation ----------
    public OrderMaster orderOfRoom(Long roomId) {
        return orders.selectOne(new LambdaQueryWrapper<OrderMaster>().eq(OrderMaster::getRoomId, roomId));
    }

    /**
     * Lock room and generate the unique order. Synchronized + transaction template
     * so concurrent duplicate requests observe the committed order (idempotent);
     * DB unique constraint on order_master.room_id is the final guard.
     */
    public OrderMaster lockRoom(Long roomId, Long ownerId, String splitType, boolean confirmOverBudget,
                                Map<Long, BigDecimal> customAmounts, String idempotencyKey) {
        synchronized (("room-lock-" + roomId).intern()) {
            return tx.execute(status -> doLock(roomId, ownerId, splitType, confirmOverBudget, customAmounts, idempotencyKey));
        }
    }

    private OrderMaster doLock(Long roomId, Long ownerId, String splitType, boolean confirmOverBudget,
                               Map<Long, BigDecimal> customAmounts, String idempotencyKey) {
        GroupRoom room = roomOr404(roomId);
        if (!room.getOwnerId().equals(ownerId)) throw BizException.forbidden();
        OrderMaster existing = orderOfRoom(roomId);
        if (existing != null) return existing; // idempotent repeat / concurrent duplicate
        expireRoomIfNeeded(room);
        if (!"ORDERING".equals(room.getStatus()))
            throw BizException.bad("房间当前状态不允许结算（" + room.getStatus() + "）");
        settleRoomProposals(roomId);
        room.setStatus("LOCKING");
        rooms.updateById(room);
        try {
            Checkout co = computeCheckout(room);
            if (co.cart().isEmpty()) throw BizException.bad("购物车为空，无法结算");
            List<Map<String, Object>> errors = new ArrayList<>();
            Merchant merchant = merchants.selectById(room.getMerchantId());
            if (merchant == null || !Boolean.TRUE.equals(merchant.getEnabled()) || !Boolean.TRUE.equals(merchant.getOpen())) {
                errors.add(errorItem(null, null, "商家暂停营业，无法下单"));
            }
            Map<Long, Integer> needByDish = new HashMap<>();
            for (CartItem c : co.cart()) {
                Dish d = dishes.selectById(c.getDishId());
                DishSpec s = specs.selectById(c.getSpecId());
                if (d == null || s == null) {
                    errors.add(errorItem(c.getDishId(), d == null ? null : d.getName(), "菜品不存在或已删除"));
                    continue;
                }
                if (!Boolean.TRUE.equals(d.getOnSale()))
                    errors.add(errorItem(d.getId(), d.getName(), "菜品已下架"));
                needByDish.merge(d.getId(), c.getQuantity(), Integer::sum);
            }
            for (Map.Entry<Long, Integer> e : needByDish.entrySet()) {
                Dish d = dishes.selectById(e.getKey());
                if (d != null && Boolean.TRUE.equals(d.getStockEnabled())
                        && (d.getStock() == null ? 0 : d.getStock()) < e.getValue())
                    errors.add(errorItem(d.getId(), d.getName(),
                            "库存不足（剩余" + (d.getStock() == null ? 0 : d.getStock()) + "，需要" + e.getValue() + "）"));
            }
            if (!errors.isEmpty()) {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("errors", errors);
                throw new BizException(400, "结算校验失败，请调整购物车后重试", data);
            }
            if (co.overBudget() && !confirmOverBudget) {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("errors", List.of());
                data.put("overBudget", true);
                throw new BizException(400, "订单金额已超过预算，请确认超预算仍继续", data);
            }
            // split
            List<SplitCalculator.Member> sm = new ArrayList<>();
            Set<Long> participants = new HashSet<>();
            for (int i = 0; i < co.members().size(); i++) {
                RoomMember m = co.members().get(i);
                sm.add(new SplitCalculator.Member(m.getUserId(),
                        co.personalTotals().getOrDefault(m.getUserId(), BigDecimal.ZERO), i));
                if (Boolean.TRUE.equals(m.getPublicShare())) participants.add(m.getUserId());
            }
            String type = splitType == null || splitType.isBlank() ? "PERSONAL" : splitType.trim().toUpperCase();
            List<SplitCalculator.Result> results;
            try {
                results = switch (type) {
                    case "PERSONAL" -> SplitCalculator.personal(sm, co.publicTotal(), participants,
                            co.packagingFee(), co.discount());
                    case "EQUAL" -> SplitCalculator.equal(sm, co.payableTotal());
                    case "CUSTOM" -> {
                        if (customAmounts == null) throw new IllegalArgumentException("自定义金额不能为空");
                        yield SplitCalculator.custom(sm, customAmounts, co.payableTotal());
                    }
                    default -> throw new IllegalArgumentException("分摊方式不正确");
                };
            } catch (IllegalArgumentException e) {
                throw BizException.bad(e.getMessage());
            }
            // reserve stock inside the same transaction
            for (Map.Entry<Long, Integer> e : needByDish.entrySet()) {
                Dish d = dishes.selectById(e.getKey());
                if (d != null && Boolean.TRUE.equals(d.getStockEnabled())) {
                    if (dishes.deductStock(d.getId(), e.getValue()) == 0)
                        throw BizException.bad("菜品「" + d.getName() + "」库存不足");
                }
            }
            OrderMaster o = new OrderMaster();
            o.setOrderNo("BW" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                    + roomId + (1000 + new Random().nextInt(9000)));
            o.setRoomId(roomId); o.setMerchantId(room.getMerchantId()); o.setOwnerId(ownerId);
            o.setSplitType(type); o.setItemsTotal(co.itemsTotal()); o.setPublicTotal(co.publicTotal());
            o.setPackagingFee(co.packagingFee()); o.setDiscount(co.discount());
            o.setTotalAmount(co.payableTotal()); o.setPayStatus("UNPAID"); o.setFulfillStatus("WAITING");
            o.setPayDeadline(LocalDateTime.now().plusMinutes(payTimeoutMinutes));
            o.setStockReleased(false); o.setIdempotencyKey(idempotencyKey);
            orders.insert(o);
            for (CartItem c : co.cart()) {
                Dish d = dishes.selectById(c.getDishId());
                DishSpec s = specs.selectById(c.getSpecId());
                BigDecimal price = s == null ? SplitCalculator.money(c.getAddPrice()) : SplitCalculator.money(s.getPrice());
                OrderItem item = new OrderItem();
                item.setOrderId(o.getId()); item.setDishId(c.getDishId()); item.setSpecId(c.getSpecId());
                item.setDishName(d == null ? "未知菜品" : d.getName());
                item.setSpecName(s == null ? null : s.getName());
                item.setPrice(price); item.setQuantity(c.getQuantity());
                item.setAmount(SplitCalculator.money(price.multiply(BigDecimal.valueOf(c.getQuantity()))));
                item.setOwnerId(Boolean.TRUE.equals(c.getPublicItem()) ? null : c.getOwnerId());
                item.setPublicItem(Boolean.TRUE.equals(c.getPublicItem()));
                item.setStockDeducted(d != null && Boolean.TRUE.equals(d.getStockEnabled()) ? c.getQuantity() : 0);
                orderItems.insert(item);
            }
            for (SplitCalculator.Result r : results) {
                OrderShare share = new OrderShare();
                share.setOrderId(o.getId()); share.setUserId(r.userId());
                share.setAmount(r.amount()); share.setDiscountAmount(r.discountAmount());
                share.setTailAmount(r.tailAmount()); share.setPayStatus("UNPAID");
                shares.insert(share);
            }
            room.setStatus("SUBMITTED");
            rooms.updateById(room);
            audit(ownerId, "LOCK_ROOM", "room:" + roomId + ",order:" + o.getId(), "SUCCESS");
            pushAfterCommit(roomId, "ORDER_CHANGED");
            return o;
        } catch (RuntimeException e) {
            // transaction rollback restores room to ORDERING and keeps the cart intact
            throw e;
        }
    }

    private Map<String, Object> errorItem(Long dishId, String dishName, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("dishId", dishId); m.put("dishName", dishName); m.put("reason", reason);
        return m;
    }

    // ---------- payment / closing ----------
    public OrderMaster orderOr404(Long orderId) {
        OrderMaster o = orders.selectById(orderId);
        if (o == null) throw BizException.notFound("订单不存在");
        return o;
    }
    public List<OrderShare> sharesOf(Long orderId) {
        return shares.selectList(new LambdaQueryWrapper<OrderShare>()
                .eq(OrderShare::getOrderId, orderId).orderByAsc(OrderShare::getId));
    }

    public PaymentRecord payOrder(Long orderId, Long userId, String idempotencyKey) {
        synchronized (("pay-" + orderId).intern()) { // per-order: members serialize, no stale PARTIAL
            return tx.execute(status -> doPay(orderId, userId, userId, idempotencyKey, true));
        }
    }

    /** Pay another member's share on their behalf (代付). Payer must be a member of the same order. */
    public PaymentRecord payForOrder(Long orderId, Long payerId, Long targetUserId, String idempotencyKey) {
        synchronized (("pay-" + orderId).intern()) {
            return tx.execute(status -> doPay(orderId, payerId, targetUserId, idempotencyKey, false));
        }
    }

    /**
     * Pay every still-unpaid share of the order in one go (一次付清全桌),
     * including the payer's own. Runs under the same per-order lock and one
     * transaction: shares already paid by someone else are skipped (never
     * charged twice), the rest are paid all-or-nothing.
     */
    public List<PaymentRecord> payAllOrder(Long orderId, Long payerId, String idempotencyKey) {
        synchronized (("pay-" + orderId).intern()) {
            return tx.execute(status -> doPayAll(orderId, payerId, idempotencyKey));
        }
    }

    private void requirePayable(OrderMaster o) {
        if ("CLOSED".equals(o.getPayStatus())) throw BizException.bad("订单已关闭，无法支付");
        if (o.getPayDeadline() != null && LocalDateTime.now().isAfter(o.getPayDeadline())
                && ("UNPAID".equals(o.getPayStatus()) || "PARTIAL".equals(o.getPayStatus())))
            throw BizException.bad("支付已超时，订单将自动关闭");
    }

    private OrderShare shareOf(Long orderId, Long userId) {
        return shares.selectOne(new LambdaQueryWrapper<OrderShare>()
                .eq(OrderShare::getOrderId, orderId).eq(OrderShare::getUserId, userId));
    }

    /**
     * Claim one share with a conditional update (CAS): only the request that
     * flips UNPAID -> PAID wins, so concurrent self-pay / pay-for / pay-all
     * can never charge the same share twice. Records the actual payer.
     */
    private PaymentRecord claimShare(OrderMaster o, OrderShare share, Long payerId, String idempotencyKey) {
        int claimed = shares.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<OrderShare>()
                        .eq("id", share.getId()).eq("pay_status", "UNPAID")
                        .set("pay_status", "PAID").set("payer_id", payerId));
        if (claimed == 0) throw BizException.conflict("该成员账单已支付，请勿重复支付");
        share.setPayStatus("PAID");
        share.setPayerId(payerId);
        PaymentRecord p = new PaymentRecord();
        p.setOrderId(o.getId()); p.setShareId(share.getId());
        p.setUserId(payerId); // actual payer; share owner is share.userId
        p.setPaymentNo("PAY" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"))
                + share.getId());
        p.setAmount(share.getAmount()); // amount always equals the member's share, never client input
        p.setStatus("SUCCESS"); p.setPayTime(LocalDateTime.now()); p.setIdempotencyKey(idempotencyKey);
        payments.insert(p);
        if (!payerId.equals(share.getUserId()))
            notify(share.getUserId(), "PAID_FOR_YOU", "有人帮你付了账单",
                    nickname(payerId) + " 已帮你支付订单 " + o.getOrderNo() + " 的账单 "
                            + SplitCalculator.money(share.getAmount()) + " 元");
        return p;
    }

    private void afterPayment(OrderMaster o, Long payerId, String action) {
        List<OrderShare> all = sharesOf(o.getId());
        boolean allPaid = all.stream().allMatch(s -> "PAID".equals(s.getPayStatus()));
        if (allPaid) {
            o.setPayStatus("PAID");
            o.setPaidTime(LocalDateTime.now());
            o.setAcceptDeadline(LocalDateTime.now().plusMinutes(acceptTimeoutMinutes));
            Merchant merchant = merchants.selectById(o.getMerchantId());
            if (merchant != null) notify(merchant.getOwnerUserId(), "ORDER_PAID", "新订单待接单",
                    "订单 " + o.getOrderNo() + " 全员已支付，请及时接单");
        } else {
            o.setPayStatus("PARTIAL");
        }
        orders.updateById(o);
        audit(payerId, action, "order:" + o.getId(), "SUCCESS");
        pushAfterCommit(o.getRoomId(), "ORDER_CHANGED");
    }

    private PaymentRecord doPay(Long orderId, Long payerId, Long targetUserId,
                                String idempotencyKey, boolean selfPay) {
        OrderMaster o = orderOr404(orderId);
        OrderShare payerShare = shareOf(orderId, payerId);
        OrderShare share = payerId.equals(targetUserId) ? payerShare : shareOf(orderId, targetUserId);
        if (share == null) throw BizException.bad("该成员不在本订单中，无法代付");
        String rejection = PureLogic.payShareRejection(payerShare != null,
                share.getPayStatus(), o.getPayStatus());
        if ("NOT_MEMBER".equals(rejection)) throw BizException.forbidden();
        if ("ALREADY_PAID".equals(rejection)) {
            if (!selfPay) throw BizException.conflict("该成员账单已支付，请勿重复支付");
            PaymentRecord exist = payments.selectOne(new LambdaQueryWrapper<PaymentRecord>()
                    .eq(PaymentRecord::getShareId, share.getId()));
            if (exist != null) {
                // Self-heal: if everyone has paid but the order still says
                // PARTIAL (legacy race), repair it instead of timing out.
                if ("PARTIAL".equals(o.getPayStatus())
                        && sharesOf(orderId).stream().allMatch(s -> "PAID".equals(s.getPayStatus()))) {
                    o.setPayStatus("PAID");
                    o.setPaidTime(LocalDateTime.now());
                    o.setAcceptDeadline(LocalDateTime.now().plusMinutes(acceptTimeoutMinutes));
                    orders.updateById(o);
                }
                return exist; // idempotent: return original payment
            }
            throw BizException.conflict("该成员账单已支付，请勿重复支付");
        }
        requirePayable(o);
        PaymentRecord p = claimShare(o, share, payerId, idempotencyKey);
        afterPayment(o, payerId, selfPay ? "PAY" : "PAY_FOR");
        return p;
    }

    private List<PaymentRecord> doPayAll(Long orderId, Long payerId, String idempotencyKey) {
        OrderMaster o = orderOr404(orderId);
        if (shareOf(orderId, payerId) == null) throw BizException.forbidden();
        requirePayable(o);
        List<OrderShare> unpaid = sharesOf(orderId).stream()
                .filter(s -> !"PAID".equals(s.getPayStatus())).toList();
        if (unpaid.isEmpty()) throw BizException.conflict("全桌账单已全部付清，请勿重复支付");
        List<PaymentRecord> rs = new ArrayList<>();
        for (OrderShare s : unpaid) rs.add(claimShare(o, s, payerId, idempotencyKey));
        afterPayment(o, payerId, "PAY_ALL");
        return rs;
    }

    /** Close order: revoke simulated payments, release reserved stock, notify members. */
    @Transactional
    public void closeOrder(OrderMaster o, String reason) {
        // Atomic claim: concurrent closers (lazy timeout + scheduler + reject)
        // must not double-release stock or double-notify.
        int claimed = orders.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<OrderMaster>()
                        .eq("id", o.getId()).ne("pay_status", "CLOSED").set("pay_status", "CLOSED"));
        if (claimed == 0) return;
        o.setPayStatus("CLOSED");
        List<PaymentRecord> ps = payments.selectList(new LambdaQueryWrapper<PaymentRecord>()
                .eq(PaymentRecord::getOrderId, o.getId()).eq(PaymentRecord::getStatus, "SUCCESS"));
        for (PaymentRecord p : ps) { p.setStatus("REVOKED"); payments.updateById(p); }
        releaseStock(o);
        for (OrderShare s : sharesOf(o.getId()))
            notify(s.getUserId(), "ORDER_CLOSED", "订单已关闭", "订单 " + o.getOrderNo() + " 已关闭：" + reason);
        audit(null, "CLOSE_ORDER", "order:" + o.getId(), reason);
        pushAfterCommit(o.getRoomId(), "ORDER_CHANGED");
    }

    public void releaseStock(OrderMaster o) {
        int claimed = orders.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<OrderMaster>()
                        .eq("id", o.getId()).eq("stock_released", false).set("stock_released", true));
        if (claimed == 0) return; // already released by a concurrent closer
        o.setStockReleased(true);
        List<OrderItem> items = orderItems.selectList(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getOrderId, o.getId()));
        Map<Long, Integer> byDish = new HashMap<>();
        for (OrderItem i : items) {
            int deducted = i.getStockDeducted() == null ? 0 : i.getStockDeducted();
            if (i.getDishId() != null && deducted > 0) byDish.merge(i.getDishId(), deducted, Integer::sum);
        }
        for (Map.Entry<Long, Integer> e : byDish.entrySet()) {
            Dish d = dishes.selectById(e.getKey());
            // Restore unconditionally: stock was reserved at lock time when the
            // dish had stock enabled; the merchant toggling it later must not
            // make the release vanish. (If it was never reserved, restoreStock
            // only affects dishes that track stock; see DishMapper guard.)
            if (d != null) dishes.restoreStock(d.getId(), e.getValue());
        }
    }

    /** Lazy timeout handling used by queries and the scheduler. */
    public void checkOrderTimeouts(OrderMaster o) {
        LocalDateTime now = LocalDateTime.now();
        if (("UNPAID".equals(o.getPayStatus()) || "PARTIAL".equals(o.getPayStatus()))
                && o.getPayDeadline() != null && now.isAfter(o.getPayDeadline())) {
            tx.executeWithoutResult(s -> closeOrder(o, "支付超时"));
        } else if ("PAID".equals(o.getPayStatus()) && "WAITING".equals(o.getFulfillStatus())
                && o.getAcceptDeadline() != null && now.isAfter(o.getAcceptDeadline())) {
            tx.executeWithoutResult(s -> markMerchantTimeout(o));
        }
    }

    /** After-sale state machine shared by merchant and admin handling. */
    @Transactional
    public AfterSale handleAfterSale(AfterSale a, String action, String opinion, Long handlerId) {
        String target = switch (action == null ? "" : action.trim().toUpperCase()) {
            case "START" -> "PROCESSING";
            case "DONE" -> "DONE";
            case "REJECT" -> "REJECTED";
            default -> throw BizException.bad("处理动作不正确");
        };
        if (!PureLogic.canAfterSale(a.getStatus(), target))
            throw BizException.bad("售后当前状态不允许此操作（" + a.getStatus() + "）");
        if (("DONE".equals(target) || "REJECTED".equals(target)) && (opinion == null || opinion.isBlank()))
            throw BizException.bad("REJECTED".equals(target) ? "拒绝售后必须填写原因" : "处理完成必须填写处理说明");
        int claimed = afterSales.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<AfterSale>()
                        .eq("id", a.getId()).eq("status", a.getStatus())
                        .set("status", target)
                        .set(opinion != null && !opinion.isBlank(), "opinion", opinion == null ? null : opinion.trim())
                        .set("handler_id", handlerId));
        if (claimed == 0) throw BizException.bad("售后状态已被他人处理，请刷新后重试");
        a.setStatus(target);
        if (opinion != null && !opinion.isBlank()) a.setOpinion(opinion.trim());
        a.setHandlerId(handlerId);
        notify(a.getUserId(), "AFTER_SALE", "售后进度更新", "您的售后申请状态已更新为 " + target);
        audit(handlerId, "HANDLE_AFTER_SALE", "afterSale:" + a.getId(), target);
        return a;
    }

    @Transactional
    public void markMerchantTimeout(OrderMaster o) {
        int claimed = orders.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<OrderMaster>()
                        .eq("id", o.getId()).eq("pay_status", "PAID").eq("fulfill_status", "WAITING")
                        .set("pay_status", "MERCHANT_TIMEOUT"));
        if (claimed == 0) return; // merchant accepted/rejected concurrently
        o.setPayStatus("MERCHANT_TIMEOUT");
        for (OrderShare s : sharesOf(o.getId()))
            notify(s.getUserId(), "MERCHANT_TIMEOUT", "商家接单超时",
                    "订单 " + o.getOrderNo() + " 商家接单超时，管理员将联系商家处理");
        List<SysUser> admins = users.selectList(new LambdaQueryWrapper<SysUser>().eq(SysUser::getRole, "ADMIN"));
        for (SysUser a : admins) notify(a.getId(), "MERCHANT_TIMEOUT", "商家接单超时",
                "订单 " + o.getOrderNo() + " 商家接单超时");
        audit(null, "MERCHANT_TIMEOUT", "order:" + o.getId(), "TIMEOUT");
        pushAfterCommit(o.getRoomId(), "ORDER_CHANGED");
    }
}
