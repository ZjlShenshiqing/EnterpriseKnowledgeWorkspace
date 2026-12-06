package com.zjl.knowledge.agent;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Agent 回答反馈请求。 */
@Data
public class AgentFeedbackRequest {
    /** 评价值。 */
    @NotBlank
    @Pattern(regexp = "(?i)good|bad")
    private String rating;

    /** 可选评论。 */
    @Size(max = 1000)
    private String comment;

    /** 拒绝客户端提供不属于反馈契约的字段。 */
    @JsonAnySetter
    public void rejectUnknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported feedback field: " + name);
    }
}
