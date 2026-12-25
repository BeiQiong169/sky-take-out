package com.sky.task;

import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
public class OrderTask {

    @Autowired
    private OrderMapper orderMapper;

    //处理超时未支付订单,每分钟处理一次
    @Scheduled(cron = "0 * * * * ?")
    public void orderTask() {
        LocalDateTime now = LocalDateTime.now();
        log.info("定时处理超时订单,{}", now);
        List<Orders> ordersList = orderMapper.getByStatusAndOrderTime(Orders.PENDING_PAYMENT, now.minusMinutes(10));
        for (Orders orders : ordersList) {
            orders.setCancelTime(now);
            orders.setCancelReason("订单超时未支付");
            orders.setStatus(Orders.CANCELLED);
            orderMapper.update(orders);
        }
    }

    /**
     * 处理长时间处于派送中的订单，每天处理一次
     */
    @Scheduled(cron = "0 0 1 * * *")
    public void processDeliveryOrder() {
        LocalDateTime now = LocalDateTime.now();
        int count = orderMapper.completeOverdueDeliveries(Orders.DELIVERY_IN_PROGRESS, Orders.COMPLETED,
                now.minusHours(1), now);
        log.info("自动完成派送订单{}条", count);
    }

}
