package com.sky.controller.admin;

import com.sky.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.bind.annotation.*;

@RestController("AdminShopController")
@Slf4j
@RequestMapping("/admin/shop")
public class ShopController {

    @Autowired
    private RedisTemplate redisTemplate;

    /**
     * 设置营业状态
     * @return
     */
    @PutMapping("/{status}")
    public Result setStatus(@PathVariable Integer status){
        log.info("当前营业状态为{}",status == 1 ? "营业中" : "打烊中" );
        redisTemplate.opsForValue().set("status",status);
        return Result.success();
    }

    /**
     * 获取营业状态
     * @return
     */
    @GetMapping("/status")
    public  Result getStatus(){
        Integer status = (Integer) redisTemplate.opsForValue().get("status");
        log.info("当前营业状态为{}",status == 1 ? "营业中" : "打烊中" );
        return Result.success(status);
    }

}
