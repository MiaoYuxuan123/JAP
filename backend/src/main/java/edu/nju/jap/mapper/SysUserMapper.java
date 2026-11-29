package edu.nju.jap.mapper;

import edu.nju.jap.model.po.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SysUserMapper {
    SysUser selectById(@Param("id") long id);

    SysUser selectByIdForUpdate(@Param("id") long id);

    SysUser selectByEmail(@Param("email") String email);

    int updateEmail(@Param("id") long id, @Param("email") String email);

    SysUser selectByUsername(@Param("username") String username);

    List<SysUser> selectAll();

    List<SysUser> selectByIds(@Param("userIds") List<Long> userIds);

    int insert(SysUser user);

    int update(SysUser user);

    int updatePassword(@Param("id") long id, @Param("passwordHash") String passwordHash);

    int rehashPassword(@Param("id") long id, @Param("passwordHash") String passwordHash);

    int deleteById(@Param("id") long id);

    int updateOnline(@Param("id") long id);

    int updateOffline(@Param("id") long id);

    int updateOfflineByTimeout();
}
