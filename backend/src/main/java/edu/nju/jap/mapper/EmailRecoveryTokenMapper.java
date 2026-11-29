package edu.nju.jap.mapper;

import edu.nju.jap.model.po.EmailRecoveryToken;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

@Mapper
public interface EmailRecoveryTokenMapper {
    int insert(EmailRecoveryToken token);

    EmailRecoveryToken selectByHash(@Param("hash") String hash);

    EmailRecoveryToken selectByHashForUpdate(@Param("hash") String hash);

    EmailRecoveryToken selectPendingVerification(@Param("userId") long userId, @Param("now") LocalDateTime now);

    int countRecent(@Param("userId") long userId, @Param("purpose") String purpose,
                    @Param("since") LocalDateTime since);

    LocalDateTime latestCreatedAt(@Param("userId") long userId, @Param("purpose") String purpose);

    int consume(@Param("id") long id, @Param("now") LocalDateTime now);

    int invalidatePurpose(@Param("userId") long userId, @Param("purpose") String purpose,
                          @Param("now") LocalDateTime now);

    int invalidateAll(@Param("userId") long userId, @Param("now") LocalDateTime now);

    int cleanup(@Param("now") LocalDateTime now, @Param("retainSince") LocalDateTime retainSince);
}
