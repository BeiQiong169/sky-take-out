package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.*;
import com.sky.entity.AddressBook;
import com.sky.entity.OrderDetail;
import com.sky.entity.Orders;
import com.sky.entity.ShoppingCart;
import com.sky.exception.AddressBookBusinessException;
import com.sky.exception.OrderBusinessException;
import com.sky.exception.ShoppingCartBusinessException;
import com.sky.mapper.AddressBookMapper;
import com.sky.mapper.OrderDetailMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.result.PageResult;
import com.sky.service.AddressBookService;
import com.sky.service.OrderService;
import com.sky.service.ShoppingCartService;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderSubmitVO;
import com.sky.vo.OrderVO;
import com.sky.websocket.WebSocketServer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
public class OrderServiceImpl implements OrderService {

    private static final int PACK_FEE_PER_ITEM = 1;
    private static final int DELIVERY_FEE = 6;
    private static final int WECHAT_PAY_METHOD = 1;

    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private AddressBookMapper addressBookMapper;
    @Autowired
    private ShoppingCartMapper shoppingCartMapper;
    @Autowired
    private OrderDetailMapper orderDetailMapper;
    @Autowired
    private ShoppingCartService shoppingCartService;
    @Autowired
    private WebSocketServer webSocketServer;

    /**
     * 用户下单
     * @param ordersSubmitDTO
     * @return
     */
    @Override
    @Transactional
    public OrderSubmitVO submit(OrdersSubmitDTO ordersSubmitDTO) {
        //判断地址和购物车是否为空
        Long userId = BaseContext.getCurrentId();
        AddressBook addressBook = addressBookMapper.getByIdAndUserId(ordersSubmitDTO.getAddressBookId(), userId);
        if (addressBook == null) {
            //地址为空
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }
        ShoppingCart shoppingCart = new ShoppingCart();
        shoppingCart.setUserId(userId);
        List<ShoppingCart> list = shoppingCartMapper.list(shoppingCart);
        if(list == null || list.isEmpty()){
            throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_IS_NULL);
        }

        int itemCount = 0;
        BigDecimal subtotal = BigDecimal.ZERO;
        for (ShoppingCart cart : list) {
            int quantity = cart.getNumber();
            itemCount += quantity;
            subtotal = subtotal.add(cart.getAmount().multiply(BigDecimal.valueOf(quantity)));
        }
        int packAmount = itemCount * PACK_FEE_PER_ITEM;
        BigDecimal amount = subtotal.add(BigDecimal.valueOf(packAmount + DELIVERY_FEE));
        BigDecimal submittedAmount = ordersSubmitDTO.getAmount();
        if (submittedAmount != null && submittedAmount.compareTo(amount) != 0) {
            log.warn("下单金额不一致，用户ID={}，请求金额={}，服务端金额={}", userId, submittedAmount, amount);
        }

        //向订单表插入一条数据;
        Orders orders = new Orders();
        BeanUtils.copyProperties(ordersSubmitDTO, orders, "amount", "packAmount", "tablewareNumber");
        orders.setAmount(amount);
        orders.setPackAmount(packAmount);
        if (ordersSubmitDTO.getTablewareNumber() != null) {
            orders.setTablewareNumber(ordersSubmitDTO.getTablewareNumber());
        }
        orders.setNumber(String.valueOf(System.currentTimeMillis()));
        orders.setStatus(Orders.PENDING_PAYMENT);
        orders.setPayStatus(Orders.UN_PAID);
        orders.setUserId(userId);
        orders.setOrderTime(LocalDateTime.now());
        orders.setPhone(addressBook.getPhone());
        orders.setConsignee(addressBook.getConsignee());
        orders.setAddress(Stream.of(addressBook.getProvinceName(), addressBook.getCityName(),
                        addressBook.getDistrictName(), addressBook.getDetail())
                .filter(Objects::nonNull)
                .collect(Collectors.joining()));
        orderMapper.insert(orders);

        //向订单明细表插入n条数据
        List<OrderDetail> orderDetails = new ArrayList<>();
        for(ShoppingCart cart:list){
            OrderDetail orderDetail = new OrderDetail();
            BeanUtils.copyProperties(cart,orderDetail);
            orderDetail.setOrderId(orders.getId());
            orderDetails.add(orderDetail);
        }
        orderDetailMapper.insertBatch(orderDetails);
        //清空当前用户购物车数据
        shoppingCartMapper.clean(shoppingCart);
        //封装成vo对象返回给controller层
        OrderSubmitVO orderSubmitVO = OrderSubmitVO.builder()
                .id(orders.getId())
                .orderTime(orders.getOrderTime())
                .orderAmount(orders.getAmount())
                .orderNumber(orders.getNumber())
                .build();
        return orderSubmitVO;
    }

    /**
     * 支付订单
     * @param paymentDTO
     * @return
     */
    @Override
    @Transactional
    public LocalDateTime payment(OrdersPaymentDTO paymentDTO) {
        if (!Integer.valueOf(WECHAT_PAY_METHOD).equals(paymentDTO.getPayMethod())) {
            throw new OrderBusinessException(MessageConstant.WECHAT_PAY_REQUIRED);
        }

        Orders orders = orderMapper.getForPayment(paymentDTO.getOrderNumber(), BaseContext.getCurrentId());
        if (orders == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        if (Orders.CANCELLED.equals(orders.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        if (Orders.PAID.equals(orders.getPayStatus())) {
            return orders.getEstimatedDeliveryTime();
        }
        if (!Orders.PENDING_PAYMENT.equals(orders.getStatus()) || !Orders.UN_PAID.equals(orders.getPayStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        orders.setStatus(Orders.TO_BE_CONFIRMED);
        orders.setPayStatus(Orders.PAID);
        orders.setPayMethod(WECHAT_PAY_METHOD);
        orders.setCheckoutTime(LocalDateTime.now());
        orderMapper.updatePayment(orders);

        Map map = new HashMap();
        map.put("type", 1);
        map.put("orderId", orders.getId());
        map.put("content","订单号" + paymentDTO.getOrderNumber());
        String JSON =  JSONObject.toJSONString(map);
        webSocketServer.sendToAllClient(JSON);


        return orders.getEstimatedDeliveryTime();
    }

    /**
     * 查询历史订单
     * @param ordersPageQueryDTO
     * @return
     */
    @Override
    public PageResult page(OrdersPageQueryDTO ordersPageQueryDTO) {
        PageHelper.startPage(ordersPageQueryDTO.getPage(),ordersPageQueryDTO.getPageSize());
        Page<OrderVO> page = orderMapper.getOrders(ordersPageQueryDTO);
        if (page.isEmpty()) {
            return new PageResult(page.getTotal(), page);
        }
        List<Long> orderIds = page.stream().map(OrderVO::getId).collect(Collectors.toList());
        Map<Long, List<OrderDetail>> detailsByOrder = orderDetailMapper.getByOrderIds(orderIds).stream()
                .collect(Collectors.groupingBy(OrderDetail::getOrderId));
        for (OrderVO order : page) {
            List<OrderDetail> details = detailsByOrder.getOrDefault(order.getId(), Collections.emptyList());
            order.setOrderDetailList(details);
            if (ordersPageQueryDTO.getUserId() == null) {
                order.setOrderDishes(details.stream()
                        .map(detail -> detail.getName() + " × " + detail.getNumber())
                        .collect(Collectors.joining("，")));
            }
        }
        return new PageResult(page.getTotal(), page);
    }

    /**
     * 查询订单详情
     * @param orderId
     * @return
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public OrderVO getDetail(Long orderId, Long userId) {
        return buildOrderVO(orderMapper.getForDetail(orderId, userId));
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public OrderVO getAdminDetail(Long orderId) {
        return buildOrderVO(orderMapper.getForDetail(orderId));
    }

    private OrderVO buildOrderVO(Orders orders) {
        if (orders == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        OrderVO orderVO = new OrderVO();
        BeanUtils.copyProperties(orders,orderVO);
        List<OrderDetail> orderDetailList = orderDetailMapper.getByOrderId(orders.getId());
        orderVO.setOrderDetailList(orderDetailList);
        return orderVO;
    }

    /**
     * 取消订单
     * @param id
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void cancelUser(Long id){
        // 与支付操作锁定同一条订单，避免读到已过期的支付状态。
        Orders ordersDB = orderMapper.getForCancel(id, BaseContext.getCurrentId());

        // 校验订单是否存在
        if (ordersDB == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        if (!Orders.PENDING_PAYMENT.equals(ordersDB.getStatus())
                && !Orders.TO_BE_CONFIRMED.equals(ordersDB.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }

        ordersDB.setCancelReason("用户取消");
        cancelOrder(ordersDB);
    }

    /**
     * 再来一单
     * @param id
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void repetition(Long id) {
        Orders orders = orderMapper.getByOrderId(id,BaseContext.getCurrentId());
        //判断订单是否为空
        if (orders == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        List<OrderDetail> orderDetailList = orderDetailMapper.getByOrderId(orders.getId());
        if (orderDetailList.isEmpty()) {
            throw new OrderBusinessException("订单中没有可加入购物车的商品");
        }
        for (OrderDetail detail : orderDetailList) {
            ShoppingCartDTO item = new ShoppingCartDTO();
            BeanUtils.copyProperties(detail, item);
            shoppingCartService.addShoppingCart(item, detail.getNumber());
        }
    }

    /**
     * 统计各个状态下订单数量
     * @return
     */
    @Override
    public OrderStatisticsVO orderByStatus() {
        OrderStatisticsVO vo = new OrderStatisticsVO();

        // 待接单
        vo.setToBeConfirmed(
                orderMapper.countByStatus(Orders.TO_BE_CONFIRMED)
        );

        // 待派送
        vo.setConfirmed(
                orderMapper.countByStatus(Orders.CONFIRMED)
        );

        // 派送中
        vo.setDeliveryInProgress(
                orderMapper.countByStatus(Orders.DELIVERY_IN_PROGRESS)
        );

        return vo;
    }

    /**
     * 接单
     * @param id
     */
    @Override
    @Transactional
    public void confirm(Long id) {
        Orders orders = lockOrderForUpdate(id, Orders.TO_BE_CONFIRMED);
        orders.setStatus(Orders.CONFIRMED);
        orderMapper.update(orders);
    }

    private Orders lockOrderForUpdate(Long id, Integer... allowedStatuses) {
        Orders orders = orderMapper.getForStatusUpdate(id);
        if (orders == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        if (!Arrays.asList(allowedStatuses).contains(orders.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        return orders;
    }

    /**
     * 拒单
     * @param ordersRejectionDTO
     */
    @Override
    @Transactional
    public void rejection(OrdersRejectionDTO ordersRejectionDTO) {
        Orders orders = lockOrderForUpdate(ordersRejectionDTO.getId(), Orders.TO_BE_CONFIRMED);
        orders.setRejectionReason(ordersRejectionDTO.getRejectionReason());
        cancelOrder(orders);
    }

    /**
     * 管理端取消订单
     * @param ordersCancelDTO
     */
    @Override
    @Transactional
    public void cancelAdmin(OrdersCancelDTO ordersCancelDTO) {
        Orders orders = lockOrderForUpdate(ordersCancelDTO.getId(), Orders.TO_BE_CONFIRMED,
                Orders.CONFIRMED, Orders.DELIVERY_IN_PROGRESS);
        orders.setCancelReason(ordersCancelDTO.getCancelReason());
        cancelOrder(orders);
    }

    private void cancelOrder(Orders orders) {
        // 与当前模拟支付流程对应，仅记录已支付订单的退款状态。
        if (Orders.PAID.equals(orders.getPayStatus())) {
            orders.setPayStatus(Orders.REFUND);
        }
        orders.setStatus(Orders.CANCELLED);
        orders.setCancelTime(LocalDateTime.now());
        orderMapper.update(orders);
    }

    /**
     * 派送订单
     * @param id
     */
    @Override
    @Transactional
    public void delivery(Long id) {
        Orders orders = lockOrderForUpdate(id, Orders.CONFIRMED);
        orders.setStatus(Orders.DELIVERY_IN_PROGRESS);
        orderMapper.update(orders);
    }

    /**
     * 完成订单
     * @param id
     */
    @Override
    @Transactional
    public void complete(Long id) {
        Orders orders = lockOrderForUpdate(id, Orders.DELIVERY_IN_PROGRESS);
        orders.setStatus(Orders.COMPLETED);
        orders.setDeliveryTime(LocalDateTime.now());
        orderMapper.update(orders);
    }

    /**
     * 催单
     * @param id
     */
    @Override
    public void remind(Long id) {
        Orders orders = orderMapper.getByOrderId(id,BaseContext.getCurrentId());
        if (orders == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        Map map = new HashMap();
        map.put("type", 2);
        map.put("orderId", orders.getId());
        map.put("content", "订单号" + orders.getNumber());
        String json = JSON.toJSONString(map);

        webSocketServer.sendToAllClient(json);
    }
}
