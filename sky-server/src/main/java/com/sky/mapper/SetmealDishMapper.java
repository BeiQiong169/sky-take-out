package com.sky.mapper;

import com.sky.entity.Dish;
import com.sky.entity.SetmealDish;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SetmealDishMapper {
    /**
     * 根据菜品Id查询套餐id
     * @param dishIds
     * @return
     */
    List<Long> getSetmealIdByDishId(List<Long> dishIds);

    /**
     * 添加套餐对应的菜品
     * @param setmealDish
     */
    void insert(SetmealDish setmealDish);

    /**
     * 删除对应菜品
     * @param setmealIds
     */
    void deleteBySetmealIds(List<Long> setmealIds);

    /**
     * 找到套餐关联的菜品信息
     * @param setmealId
     */
    List<Dish> getDish(Long setmealId);

    /**
     * 通过套餐id获取配套菜品
     * @param setmealId
     * @return
     */
    @Select("select * from setmeal_dish where setmeal_id = #{setmealId}")
    List<SetmealDish> getBySetmealId(Long setmealId);

    /**
     * 修改套餐对应菜品
     * @param setmealDish
     */
    void update(SetmealDish setmealDish);
}
