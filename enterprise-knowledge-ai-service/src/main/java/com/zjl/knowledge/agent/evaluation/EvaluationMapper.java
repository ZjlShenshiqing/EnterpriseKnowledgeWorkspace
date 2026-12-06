package com.zjl.knowledge.agent.evaluation;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;
import java.util.Map;

/** 保存不可变的评估数据集和运行结果。 */
@Mapper
public interface EvaluationMapper {
    /** 新建数据集快照。 */
    @Insert("INSERT INTO kb_eval_dataset (id, version, name, samples_json, created_by) VALUES (#{id}, #{version}, #{name}, #{samples}, #{userId})")
    int insertDataset(@Param("id") long id, @Param("version") String version, @Param("name") String name,
                      @Param("samples") String samples, @Param("userId") long userId);

    /** 按 ID 读取数据集。 */
    @Select("SELECT samples_json FROM kb_eval_dataset WHERE id=#{id}")
    String findSamples(@Param("id") long id);

    /** 列出近期数据集，不返回证据正文。 */
    @Select("SELECT id, version, name, created_by, created_at FROM kb_eval_dataset ORDER BY created_at DESC, id DESC LIMIT #{limit}")
    List<Map<String, Object>> listDatasets(@Param("limit") int limit);

    /** 持久化一次只读评估结果。 */
    @Insert("INSERT INTO kb_eval_run (id, dataset_id, kb_id, top_k, metrics_json, created_by) "
            + "VALUES (#{id}, #{datasetId}, #{kbId}, #{topK}, #{metrics}, #{userId})")
    int insertRun(@Param("id") long id, @Param("datasetId") long datasetId, @Param("kbId") long kbId,
                  @Param("topK") int topK, @Param("metrics") String metrics, @Param("userId") long userId);

    /** 读取已保存的指标。 */
    @Select("SELECT metrics_json FROM kb_eval_run WHERE id=#{id}")
    String findRun(@Param("id") long id);

    /** 新建待审核的候选样本。 */
    @Insert("INSERT INTO kb_eval_candidate (id, sample_json, status, created_by) VALUES (#{id}, #{sample}, 'PENDING_REVIEW', #{userId})")
    int insertCandidate(@Param("id") long id, @Param("sample") String sample, @Param("userId") long userId);

    /** 条件审核，避免并发覆盖。 */
    @Update("UPDATE kb_eval_candidate SET status=#{status}, review_reason=#{reason}, reviewed_by=#{userId}, reviewed_at=NOW() "
            + "WHERE id=#{id} AND status='PENDING_REVIEW'")
    int reviewCandidate(@Param("id") long id, @Param("status") String status, @Param("reason") String reason, @Param("userId") long userId);

    /** 锁定候选样本用于发布。 */
    @Select("SELECT status, sample_json FROM kb_eval_candidate WHERE id=#{id} FOR UPDATE")
    Map<String, Object> lockCandidate(@Param("id") long id);

    /** 列出近期候选。 */
    @Select("SELECT id, status, created_by, created_at, reviewed_by, reviewed_at FROM kb_eval_candidate ORDER BY created_at DESC, id DESC LIMIT 100")
    List<Map<String, Object>> listCandidates();

    /** 读取待审核内容。 */
    @Select("SELECT id, sample_json, status, review_reason, created_by, created_at, reviewed_by, reviewed_at FROM kb_eval_candidate WHERE id=#{id}")
    Map<String, Object> findCandidate(@Param("id") long id);

    /** 写入审核日志。 */
    @Insert("INSERT INTO kb_eval_candidate_audit (id, candidate_id, action, reason, operator_id) VALUES (#{id}, #{candidateId}, #{action}, #{reason}, #{userId})")
    int insertCandidateAudit(@Param("id") long id, @Param("candidateId") long candidateId, @Param("action") String action,
                             @Param("reason") String reason, @Param("userId") long userId);

    /** 保存只读影子比较结果。 */
    @Insert("INSERT INTO kb_shadow_comparison (id, kb_id, candidate_collection, query_hash, result_json, created_by) "
            + "VALUES (#{id}, #{kbId}, #{collection}, #{queryHash}, #{result}, #{userId})")
    int insertShadow(@Param("id") long id, @Param("kbId") long kbId, @Param("collection") String collection,
                     @Param("queryHash") String queryHash, @Param("result") String result, @Param("userId") long userId);

    /** 读取已保存的对比结果。 */
    @Select("SELECT result_json FROM kb_shadow_comparison WHERE id=#{id} AND created_by=#{userId}")
    String findShadow(@Param("id") long id, @Param("userId") long userId);
}
