package edu.nju.jap.mapper;

import edu.nju.jap.model.po.Task;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface TaskMapper {
    List<Task> homeSummary(@Param("userId") long userId, @Param("teacher") boolean teacher);

    Task selectById(@Param("id") int id);

    List<Task> selectAll(@Param("status") String status, @Param("keyword") String keyword);

    List<Task> selectByUserId(@Param("userId") long userId);

    List<Task> selectByCreatorId(@Param("userId") long userId,
                                 @Param("status") String status,
                                 @Param("keyword") String keyword);

    List<Task> selectPage(@Param("userId") long userId,
                          @Param("admin") boolean admin,
                          @Param("status") String status,
                          @Param("keyword") String keyword,
                          @Param("ascending") boolean ascending,
                          @Param("offset") int offset,
                          @Param("limit") int limit);

    int countPage(@Param("userId") long userId,
                  @Param("admin") boolean admin,
                  @Param("status") String status,
                  @Param("keyword") String keyword);

    List<Task> selectByUserPage(@Param("userId") long userId,
                                @Param("keyword") String keyword,
                                @Param("ascending") boolean ascending,
                                @Param("offset") int offset,
                                @Param("limit") int limit);

    int countByUser(@Param("userId") long userId, @Param("keyword") String keyword);

    int insert(Task task);

    int updateStatus(@Param("id") int id, @Param("status") String status);

    int countByGuideVersionId(@Param("id") int id);

    int deleteById(@Param("id") int id);

    int updateDeadline(@Param("id") int id, @Param("deadline") LocalDateTime deadline);

    int updateBasicInfo(@Param("id") int id, @Param("title") String title, @Param("description") String description);

    List<Task> selectApproachingSegDeadline();

    List<Task> selectApproachingAnnotDeadline();

    int markSegDeadlineReminded(@Param("id") int id);

    int markAnnotDeadlineReminded(@Param("id") int id);

    int updateSegDeadline(@Param("id") int id, @Param("deadline") LocalDateTime deadline);

    int updateReminderHours(@Param("id") int id, @Param("segHours") int segHours, @Param("annotHours") int annotHours);
}
