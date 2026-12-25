package com.sky.controller.notify;

import com.sky.dto.OrdersPaymentDTO;
import com.sky.result.Result;
import com.sky.service.OrderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Map;

@RestController
@RequestMapping("/user/order")
public class PayNotifyController {

    @Autowired
    private OrderService orderService;

    @PutMapping("/payment")
    public Result<Map<String, LocalDateTime>> payment(@RequestBody OrdersPaymentDTO paymentDTO) {
        LocalDateTime estimatedDeliveryTime = orderService.payment(paymentDTO);
        return Result.success(Collections.singletonMap("estimatedDeliveryTime", estimatedDeliveryTime));
    }



}
