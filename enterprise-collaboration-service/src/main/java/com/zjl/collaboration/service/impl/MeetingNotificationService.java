package com.zjl.collaboration.service.impl;

import com.zjl.collaboration.entity.SysMeeting;
import com.zjl.collaboration.mapper.MeetingNotificationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;

/** 管理会议创建人的站内通知。 */
@Service
@RequiredArgsConstructor
public class MeetingNotificationService {
    private final MeetingNotificationMapper mapper;

    /** 在创建会议的事务中写入通知。 */
    public void created(SysMeeting meeting) {
        String content = "您创建的「" + meeting.getTitle() + "」将于 " + meeting.getDate() + " "
                + meeting.getStartTime() + " 举行。";
        if ("线上-Zoom".equals(meeting.getRoom()) && (meeting.getJoinUrl() == null || meeting.getJoinUrl().isBlank())) {
            content += " Zoom 会议创建失败，请检查会议详情。";
        }
        if (mapper.insert(meeting.getCreatorId(), meeting.getId(), "会议通知", content) != 1) {
            throw new IllegalStateException("会议通知保存失败");
        }
    }

    /** 返回当前用户的通知和未读数。 */
    public Map<String, Object> list(Long userId) {
        List<Map<String, Object>> items = mapper.list(userId);
        return Map.of("items", items, "unread", mapper.unread(userId));
    }

    /** 仅将当前用户的通知标记已读。 */
    public void markRead(Long id, Long userId) { mapper.markRead(id, userId); }
}
