package com.zjl.knowledge.agent.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Agent 回答反馈持久化。 */
@Mapper
public interface AgentFeedbackMapper {

    /** 新增或更新同一用户对同一回答的反馈。 */
    @Insert("INSERT INTO kb_agent_feedback (id, message_id, session_id, user_id, rating, comment) "
            + "VALUES (#{id}, #{messageId}, #{sessionId}, #{userId}, #{rating}, #{comment}) "
            + "ON DUPLICATE KEY UPDATE rating = VALUES(rating), comment = VALUES(comment)")
    int upsert(@Param("id") long id, @Param("messageId") Long messageId, @Param("sessionId") Long sessionId,
               @Param("userId") Long userId, @Param("rating") String rating, @Param("comment") String comment);
}
