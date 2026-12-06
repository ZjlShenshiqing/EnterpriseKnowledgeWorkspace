package com.zjl.collaboration.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;
import java.util.Map;

/** 会议创建人的站内通知。 */
@Mapper
public interface MeetingNotificationMapper {
    /** 写入会议通知。 */
    @Insert("INSERT INTO sys_meeting_notification (user_id,meeting_id,title,content) VALUES (#{userId},#{meetingId},#{title},#{content})")
    int insert(@Param("userId") Long userId, @Param("meetingId") Long meetingId,
               @Param("title") String title, @Param("content") String content);

    /** 查询用户最近的通知。 */
    @Select("SELECT id,meeting_id AS meetingId,title,content,is_read AS isRead,created_at AS createdAt "
            + "FROM sys_meeting_notification WHERE user_id=#{userId} ORDER BY id DESC LIMIT 20")
    List<Map<String, Object>> list(@Param("userId") Long userId);

    /** 统计用户未读通知。 */
    @Select("SELECT COUNT(*) FROM sys_meeting_notification WHERE user_id=#{userId} AND is_read=0")
    long unread(@Param("userId") Long userId);

    /** 只能标记本人通知。 */
    @Update("UPDATE sys_meeting_notification SET is_read=1 WHERE id=#{id} AND user_id=#{userId}")
    int markRead(@Param("id") Long id, @Param("userId") Long userId);
}
