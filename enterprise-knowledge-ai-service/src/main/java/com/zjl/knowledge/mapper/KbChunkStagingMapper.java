package com.zjl.knowledge.mapper;

import com.zjl.knowledge.entity.KbDocumentChunk;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/** 未发布的分块生成结果，按可靠任务隔离。 */
@Mapper
public interface KbChunkStagingMapper {
    /** 删除可重新生成的暂存项。 */
    @Delete("DELETE FROM kb_chunk_staging_item WHERE task_id=#{taskId}")
    int deleteItems(@Param("taskId") Long taskId);

    /** 删除可重新生成的暂存头。 */
    @Delete("DELETE FROM kb_chunk_staging WHERE task_id=#{taskId}")
    int deleteHeader(@Param("taskId") Long taskId);

    /** 删除被删除文档的未发布分块。 */
    @Delete("DELETE FROM kb_chunk_staging_item WHERE document_id=#{documentId}")
    int deleteItemsForDocument(@Param("documentId") Long documentId);

    /** 删除被删除文档的未发布分块头。 */
    @Delete("DELETE FROM kb_chunk_staging WHERE document_id=#{documentId}")
    int deleteHeadersForDocument(@Param("documentId") Long documentId);

    /** 保存本次生成的文档摘要及切片数量。 */
    @Insert("INSERT INTO kb_chunk_staging (task_id, document_id, content_text, summary, chunk_count) "
            + "VALUES (#{taskId}, #{documentId}, #{text}, #{summary}, #{count})")
    int insertHeader(@Param("taskId") Long taskId, @Param("documentId") Long documentId,
                     @Param("text") String text, @Param("summary") String summary, @Param("count") int count);

    /** 保存未发布的单个分块。 */
    @Insert("INSERT INTO kb_chunk_staging_item (task_id,id,document_id,chunk_index,chunk_text,content_hash,"
            + "char_count,token_count,vector_id,enabled,metadata_json,created_by,updated_by,created_at,updated_at) "
            + "VALUES (#{taskId},#{c.id},#{c.documentId},#{c.chunkIndex},#{c.chunkText},#{c.contentHash},"
            + "#{c.charCount},#{c.tokenCount},#{c.vectorId},#{c.enabled},#{c.metadataJson},#{c.createdBy},"
            + "#{c.updatedBy},#{c.createdAt},#{c.updatedAt})")
    int insertItem(@Param("taskId") Long taskId, @Param("c") KbDocumentChunk chunk);

    /** 按顺序读取本次生成的暂存分块。 */
    @Select("SELECT id,document_id,chunk_index,chunk_text,content_hash,char_count,token_count,vector_id,enabled,"
            + "metadata_json,created_by,updated_by,created_at,updated_at FROM kb_chunk_staging_item "
            + "WHERE task_id=#{taskId} AND document_id=#{documentId} ORDER BY chunk_index")
    List<KbDocumentChunk> selectItems(@Param("taskId") Long taskId, @Param("documentId") Long documentId);

    /** 读取本次生成的预期分块数。 */
    @Select("SELECT chunk_count FROM kb_chunk_staging WHERE task_id=#{taskId} AND document_id=#{documentId}")
    Integer expectedCount(@Param("taskId") Long taskId, @Param("documentId") Long documentId);

    /** 将暂存结果复制到正式分块表。 */
    @Insert("INSERT INTO kb_document_chunk (id,document_id,chunk_index,chunk_text,content_hash,char_count,token_count,"
            + "vector_id,enabled,metadata_json,created_by,updated_by,created_at,updated_at) "
            + "SELECT id,document_id,chunk_index,chunk_text,content_hash,char_count,token_count,vector_id,enabled,"
            + "metadata_json,created_by,updated_by,created_at,updated_at FROM kb_chunk_staging_item "
            + "WHERE task_id=#{taskId} AND document_id=#{documentId}")
    int publishItems(@Param("taskId") Long taskId, @Param("documentId") Long documentId);

    /** 在同一事务内发布对应文档内容和状态。 */
    @Update("UPDATE kb_document d JOIN kb_chunk_staging s ON s.document_id=d.id "
            + "SET d.content_text=s.content_text, d.summary=s.summary, d.chunk_count=s.chunk_count, "
            + "d.status='SUCCESS', d.updated_at=NOW() WHERE s.task_id=#{taskId} AND d.id=#{documentId} "
            + "AND d.status='RUNNING' AND d.deleted=0")
    int publishDocument(@Param("taskId") Long taskId, @Param("documentId") Long documentId);
}
