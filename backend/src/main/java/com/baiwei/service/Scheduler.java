package com.baiwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.entity.GroupRoom;
import com.baiwei.entity.OrderMaster;
import com.baiwei.entity.RoomProposal;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/** Periodic jobs: room expiry, proposal settlement, payment/accept timeouts. */
@Component
public class Scheduler {
    private final CoreService core;
    public Scheduler(CoreService core) { this.core = core; }

    @Scheduled(fixedDelayString = "${baiwei.scheduler.delay-ms:30000}")
    public void run() {
        LocalDateTime now = LocalDateTime.now();
        try {
            List<GroupRoom> expiredRooms = core.rooms().selectList(new LambdaQueryWrapper<GroupRoom>()
                    .eq(GroupRoom::getStatus, "ORDERING").lt(GroupRoom::getDeadline, now));
            for (GroupRoom room : expiredRooms) core.expireRoomIfNeeded(room);

            List<RoomProposal> expiredProposals = core.proposals().selectList(new LambdaQueryWrapper<RoomProposal>()
                    .eq(RoomProposal::getStatus, "VOTING").lt(RoomProposal::getDeadline, now));
            for (RoomProposal p : expiredProposals) core.settleProposal(p);

            List<OrderMaster> payTimeout = core.orders().selectList(new LambdaQueryWrapper<OrderMaster>()
                    .in(OrderMaster::getPayStatus, "UNPAID", "PARTIAL").lt(OrderMaster::getPayDeadline, now));
            for (OrderMaster o : payTimeout) core.checkOrderTimeouts(o);

            List<OrderMaster> acceptTimeout = core.orders().selectList(new LambdaQueryWrapper<OrderMaster>()
                    .eq(OrderMaster::getPayStatus, "PAID").eq(OrderMaster::getFulfillStatus, "WAITING")
                    .lt(OrderMaster::getAcceptDeadline, now));
            for (OrderMaster o : acceptTimeout) core.checkOrderTimeouts(o);
        } catch (Exception ignored) {
            // next run retries; never let the scheduler thread die
        }
    }
}
