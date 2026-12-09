package com.cooling.platform.mapper;

import com.cooling.platform.entity.SystemConfig;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 系统配置数据访问接口。
 *
 * <p>单表键值读写，按项目约定使用注解映射。</p>
 *
 * @author 宋明军
 * @since 1.0.0
 */
@Mapper
public interface SystemConfigMapper {

    /**
     * 按键查询配置。
     *
     * @param key 配置键
     * @return 配置项，不存在时返回 {@code null}
     */
    @Select("SELECT config_key, config_value, remark, update_time FROM system_config WHERE config_key = #{key}")
    SystemConfig selectByKey(@Param("key") String key);

    /**
     * 写入或更新配置值：键存在时只覆盖值，保留原有备注。
     *
     * @param key   配置键
     * @param value 配置值
     * @return 影响行数
     */
    @Insert("INSERT INTO system_config (config_key, config_value, remark, update_time)"
            + " VALUES (#{key}, #{value}, #{remark}, datetime('now', 'localtime'))"
            + " ON CONFLICT(config_key) DO UPDATE SET config_value = excluded.config_value,"
            + " update_time = datetime('now', 'localtime')")
    int upsert(@Param("key") String key, @Param("value") String value, @Param("remark") String remark);
}
