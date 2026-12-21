package com.baiwei.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baiwei.entity.Dish;
import org.apache.ibatis.annotations.Mapper;
@Mapper
public interface DishMapper extends BaseMapper<Dish> {
    @org.apache.ibatis.annotations.Update("UPDATE dish SET stock = stock - #{qty} WHERE id = #{id} AND stock >= #{qty}")
    int deductStock(@org.apache.ibatis.annotations.Param("id") Long id, @org.apache.ibatis.annotations.Param("qty") int qty);
    @org.apache.ibatis.annotations.Update("UPDATE dish SET stock = stock + #{qty} WHERE id = #{id}")
    int restoreStock(@org.apache.ibatis.annotations.Param("id") Long id, @org.apache.ibatis.annotations.Param("qty") int qty);
}
