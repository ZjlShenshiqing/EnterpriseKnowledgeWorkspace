package com.zjl.collaboration.service;

import com.zjl.collaboration.entity.SysMeeting;
import com.zjl.collaboration.mapper.MeetingNotificationMapper;
import com.zjl.collaboration.service.impl.MeetingNotificationService;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MeetingNotificationServiceTest {
    @Test
    void createsOwnerNotificationAndWarnsWhenZoomLinkMissing() {
        var mapper = mock(MeetingNotificationMapper.class);
        var service = new MeetingNotificationService(mapper);
        var meeting = new SysMeeting();
        meeting.setId(42L); meeting.setCreatorId(7L); meeting.setTitle("周会");
        meeting.setDate(LocalDate.of(2026, 12, 7)); meeting.setStartTime("15:00");
        meeting.setRoom("线上-Zoom");
        when(mapper.insert(anyLong(), anyLong(), anyString(), anyString())).thenReturn(1);
        service.created(meeting);
        verify(mapper).insert(eq(7L), eq(42L), eq("会议通知"), argThat(text -> text.contains("周会") && text.contains("Zoom")));
    }

    @Test
    void markReadIsScopedToOwner() {
        var mapper = mock(MeetingNotificationMapper.class);
        var service = new MeetingNotificationService(mapper);
        service.markRead(42L, 7L);
        verify(mapper).markRead(42L, 7L);
    }
}
