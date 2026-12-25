package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.dto.GoodsSalesDTO;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.entity.Orders;
import com.sky.vo.OrderVO;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface OrderMapper {
    /**
     * 插入数据
     * @param orders
     */
    void insert(Orders orders);

    @Select("select id, status, pay_status, estimated_delivery_time from orders " +
            "where number = #{number} and user_id = #{userId} for update")
    Orders getForPayment(@Param("number") String number, @Param("userId") Long userId);

    @Update("update orders set status = #{status}, pay_status = #{payStatus}, " +
            "pay_method = #{payMethod}, checkout_time = #{checkoutTime} where id = #{id}")
    void updatePayment(Orders orders);

    /**
     * 根据 orders 表属性动态查询订单（userId 必传用于数据隔离，其余条件可选）
     * @param orders 查询条件
     * @return 分页订单列表
     */
    Page<OrderVO> getOrders(OrdersPageQueryDTO orders);

    /**
     * 用户端按订单和下单用户查询
     * @param orderId
     * @param userId
     * @return
     */
    Orders getByOrderId(@Param("orderId") Long orderId, @Param("userId") Long userId);

    // 管理端只按订单 ID 查询
    default Orders getByOrderId(Long orderId) {
        return getForDetail(orderId);
    }

    Orders getForDetail(@Param("orderId") Long orderId);

    // 用户端始终校验订单归属
    default Orders getForDetail(Long orderId, Long userId) {
        return getByOrderId(orderId, userId);
    }

    @Select("select id, status, pay_status from orders where id = #{id} and user_id = #{userId} for update")
    Orders getForCancel(@Param("id") Long id, @Param("userId") Long userId);

    @Select("select id, status, pay_status from orders where id = #{id} for update")
    Orders getForStatusUpdate(@Param("id") Long id);

    /**
     * 根据id删除订单
     * @param id
     */
    @Delete("delete from orders where id = #{id}")
    void deleteById(Long id);

    /**
     * 修改信息
     * @param orders
     */
    void update(Orders orders);

    /**
     * 统计某一状态下的订单数量
     * @param status
     * @return
     */
    @Select("select count(*) from orders where status = #{status}")
    int countByStatus(int status);

    /**
     * 根据下单时间和状态获取订单
     * @param status
     * @param time
     * @return
     */
    @Select("select * from orders where status = #{status} and order_time < #{time}")
    List<Orders> getByStatusAndOrderTime(@Param("status") Integer status, @Param("time") LocalDateTime time);

    @Update("update orders set status = #{completed}, delivery_time = #{deliveryTime} " +
            "where status = #{delivering} and order_time < #{cutoff}")
    int completeOverdueDeliveries(@Param("delivering") Integer delivering, @Param("completed") Integer completed,
                                  @Param("cutoff") LocalDateTime cutoff, @Param("deliveryTime") LocalDateTime deliveryTime);

    /**
     * 统计当天营业额
     * @param map
     * @return
     */
    Double sumByMap(Map<String, Object> map);

    /**
     * 通过时间和状态获取订单数量
     * @param beginTime
     * @param endTime
     * @param status 为空时统计全部订单
     */
    int countByTimeAndStatus(@Param("beginTime") LocalDateTime beginTime,
                             @Param("endTime") LocalDateTime endTime,
                             @Param("status") Integer status);

    List<GoodsSalesDTO> getSalesTop10(@Param("beginTime") LocalDateTime beginTime,
                                     @Param("endTime") LocalDateTime endTime,
                                     @Param("status") Integer status);
}
