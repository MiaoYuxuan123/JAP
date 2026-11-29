package edu.nju.jap.mapper;

import edu.nju.jap.model.po.SegmentationSnapshot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface SegmentationSnapshotMapper {
    SegmentationSnapshot selectByTaskAndDoc(@Param("taskId") int taskId,
                                             @Param("taskDocumentId") int taskDocumentId);
    List<SegmentationSnapshot> selectByTaskIds(@Param("taskIds") List<Integer> taskIds);
    int insert(SegmentationSnapshot snapshot);
    int update(SegmentationSnapshot snapshot);
    int deleteByTaskAndDoc(@Param("taskId") int taskId,
                            @Param("taskDocumentId") int taskDocumentId);
    int deleteByTaskId(@Param("taskId") int taskId);
}
