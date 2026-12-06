package com.zjl.knowledge.agent.evaluation;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;
import java.util.Map;

/** 候选集合构建记录。 */
@Mapper
public interface CandidateGenerationMapper {
    /** 在创建集合前登记。 */
    @Insert("INSERT INTO kb_candidate_generation (id,kb_id,collection_name,retrieval_mode,status,document_count,created_by) "
            + "VALUES (#{id},#{kbId},#{collection},#{mode},'BUILDING',#{count},#{userId})")
    int insert(@Param("id") long id, @Param("kbId") long kbId, @Param("collection") String collection,
               @Param("mode") String mode, @Param("userId") long userId, @Param("count") int count);

    /** 仅构建中的记录允许完成。 */
    @Update("UPDATE kb_candidate_generation SET status=#{status},indexed_count=#{indexed},skipped_count=#{skipped},"
            + "failed_ids_json=#{failed},updated_at=CURRENT_TIMESTAMP WHERE id=#{id} AND status='BUILDING'")
    int finish(@Param("id") long id, @Param("status") String status, @Param("indexed") int indexed,
               @Param("skipped") int skipped, @Param("failed") String failed);

    /** 写入构建失败状态。 */
    @Update("UPDATE kb_candidate_generation SET status='FAILED',updated_at=CURRENT_TIMESTAMP WHERE id=#{id} AND status='BUILDING'")
    int fail(@Param("id") long id);

    /** 查询本人最近的候选集合。 */
    @Select("SELECT id,kb_id,collection_name,retrieval_mode,status,document_count,indexed_count,skipped_count,"
            + "failed_ids_json,created_at,updated_at FROM kb_candidate_generation WHERE created_by=#{userId} "
            + "ORDER BY created_at DESC,id DESC LIMIT 100")
    List<Map<String, Object>> list(@Param("userId") long userId);

    /** 查询本人已构建完成的候选，不暴露其他状态或用户的信息。 */
    @Select("SELECT kb_id,collection_name,retrieval_mode FROM kb_candidate_generation "
            + "WHERE id=#{id} AND created_by=#{userId} AND status='SHADOW_READY'")
    Map<String, Object> findShadowReady(@Param("id") long id, @Param("userId") long userId);
}
