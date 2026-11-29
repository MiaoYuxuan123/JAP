package edu.nju.jap.mapper;

import edu.nju.jap.model.po.MailServiceConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MailServiceConfigMapper {
    MailServiceConfig select();
    int insert(MailServiceConfig value);
    int update(@Param("value") MailServiceConfig value, @Param("expectedRevision") long expectedRevision);
}
