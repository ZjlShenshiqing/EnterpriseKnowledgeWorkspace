package com.zjl.collaboration.web;

import com.zjl.collaboration.service.impl.MeetingNotificationService;
import com.zjl.common.response.Result;
import com.zjl.common.response.Results;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

/** 当前用户的会议通知接口。 */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class MeetingNotificationController {
    private final MeetingNotificationService notifications;

    /** 获取本人最近通知和未读数。 */
    @GetMapping
    public Result<Map<String, Object>> list(@RequestHeader("X-User-Id") Long userId) {
        return Results.success(notifications.list(userId));
    }

    /** 标记本人通知已读。 */
    @PostMapping("/{id}/read")
    public Result<Void> markRead(@PathVariable("id") Long id, @RequestHeader("X-User-Id") Long userId) {
        notifications.markRead(id, userId);
        return Results.success();
    }
}
