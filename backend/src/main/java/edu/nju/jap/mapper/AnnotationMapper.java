package edu.nju.jap.mapper;

import edu.nju.jap.model.po.AnnotationPo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AnnotationMapper {
    String RECORD_ANNOTATION = "ANNOTATION";
    String RECORD_ARBITRATION = "ARBITRATION";
    String RECORD_SEGMENTATION = "SEGMENTATION";
    String RECORD_SEGMENTATION_ARBITRATION = "SEGMENTATION_ARBITRATION";

    AnnotationPo selectByScope(@Param("taskId") long taskId, @Param("documentId") long documentId,
                               @Param("userId") long userId, @Param("recordType") String recordType);

    int insert(AnnotationPo annotation);

    int updateStatus(AnnotationPo annotation);

    int updateLayout(@Param("id") long id, @Param("layoutJson") String layoutJson);

    int deleteById(@Param("id") long id);

    int deleteByTaskId(@Param("taskId") int taskId);

    int countSubmittedByTaskDocument(@Param("taskId") int taskId, @Param("documentId") int documentId);

    int countSubmittedByTaskDocumentAndType(@Param("taskId") int taskId, @Param("documentId") int documentId,
                                             @Param("recordType") String recordType);

    List<AnnotationPo> selectByTaskAndUser(@Param("taskId") int taskId, @Param("userId") long userId);

    List<AnnotationPo> selectByTaskAndDocument(@Param("taskId") int taskId, @Param("documentId") int documentId);

    List<AnnotationPo> selectSubmittedByTaskIds(@Param("taskIds") List<Integer> taskIds);
}
