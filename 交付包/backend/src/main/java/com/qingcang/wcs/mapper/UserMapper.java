package com.qingcang.wcs.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qingcang.wcs.entity.User;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper extends BaseMapper<User> {
}
