package edu.nju.jap.mapper;

import edu.nju.jap.model.entity.Message;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface MessageMapper {

    // Keep the inbox and counters scoped to tasks reachable from the current user's lists.
    String VISIBLE = """
        FROM message n WHERE n.user_id = #{userId} AND (
            n.task_id IS NULL OR
            (LEFT(n.type, 9) = 'TEACHING_' AND EXISTS (
                SELECT 1 FROM teaching_assignment a JOIN teaching_class c ON c.id = a.class_id
                WHERE a.id = n.task_id AND (
                    (#{creator} AND a.owner_id = n.user_id) OR
                    (NOT #{creator} AND EXISTS (SELECT 1 FROM teaching_assignee aa
                        WHERE aa.assignment_id = a.id AND aa.user_id = n.user_id))
                )
            )) OR
            (LEFT(n.type, 9) <> 'TEACHING_' AND EXISTS (
                SELECT 1 FROM task t WHERE t.id = n.task_id
                AND COALESCE(t.description, '') NOT LIKE '[INTERNAL_GOLD]%'
                AND COALESCE(t.description, '') <> '教师独自完成标注后写回案例库'
                AND (t.creator_id = n.user_id OR (NOT #{creator} AND EXISTS (
                    SELECT 1 FROM task_member m WHERE m.task_id = t.id AND m.user_id = n.user_id
                )))
                AND (n.task_document_id IS NULL OR EXISTS (
                    SELECT 1 FROM task_document d WHERE d.id = n.task_document_id AND d.task_id = t.id
                ))
            ))
        )
        """;

    @Select("SELECT n.* " + VISIBLE + " ORDER BY n.created_at DESC, n.id DESC")
    List<Message> selectByUserId(@Param("userId") long userId, @Param("creator") boolean creator);

    @Select("SELECT COUNT(*) FROM (SELECT DISTINCT n.task_id, n.type, "
            + "CASE WHEN n.task_id IS NULL THEN n.id ELSE 0 END AS standalone_id "
            + VISIBLE + " AND n.is_read = 0) unread_groups")
    int countUnread(@Param("userId") long userId, @Param("creator") boolean creator);

    @Insert("INSERT INTO message (user_id, type, title, content, task_id, task_document_id, data_id, is_read, created_at) " +
            "VALUES (#{userId}, #{type}, #{title}, #{content}, #{taskId}, #{taskDocumentId}, #{dataId}, 0, NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Message message);

    @Update("""
        <script>
        UPDATE message SET is_read = 1 WHERE user_id = #{userId} AND is_read = 0 AND id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        </script>
        """)
    int markSelected(@Param("userId") long userId, @Param("ids") List<Long> ids);

    @Update("""
        UPDATE message SET is_read = 1
        WHERE user_id = #{userId} AND task_id = #{taskId} AND is_read = 0
          AND (type = 'TEACHING_TASK' OR (type = 'TEACHING_REMINDER' AND NOT EXISTS (
              SELECT 1 FROM teaching_assignment_case c WHERE c.assignment_id = #{taskId}
              AND NOT EXISTS (
                  SELECT 1 FROM teaching_submission s WHERE s.assignment_id = #{taskId}
                    AND s.assignment_case_id = c.id AND s.user_id = #{userId}
              )
          )))
        """)
    int markTeachingSubmitted(@Param("userId") long userId, @Param("taskId") long taskId);

    @Update("""
        UPDATE message SET is_read = 1 WHERE user_id = #{userId} AND task_id = #{taskId}
          AND task_document_id = #{documentId} AND type = 'SUBMISSION' AND is_read = 0
        """)
    int markReviewHandled(@Param("userId") long userId, @Param("taskId") long taskId,
                          @Param("documentId") long documentId);

    @Update("UPDATE message SET is_read = 1 WHERE id = #{id} AND user_id = #{userId}")
    int markRead(@Param("id") long id, @Param("userId") long userId);

    @Update("UPDATE message SET is_read = 1 WHERE user_id = #{userId} AND is_read = 0")
    int markAllRead(@Param("userId") long userId);

    @Delete("DELETE FROM message WHERE user_id = #{userId} AND is_read = 1")
    int deleteRead(@Param("userId") long userId);
}
