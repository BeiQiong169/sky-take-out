package com.sky.mapper;

import com.sky.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface UserMapper {

    @Select("select * from user where openid = #{openid}")
    User getByOpenid(String openid);

    void insert(User user);

    /**
     * 根据时间获取使用者总数
     * @param begin
     * @param end
     * @return
     */
    int countByTime(@Param("begin") LocalDateTime begin, @Param("end") LocalDateTime end);
}
