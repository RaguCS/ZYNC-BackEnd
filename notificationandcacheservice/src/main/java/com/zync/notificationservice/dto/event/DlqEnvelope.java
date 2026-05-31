package com.zync.notificationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DlqEnvelope {
    private String  originalTopic;
    private String  originalKey;
    private String  originalPayload;
    private int     retryCount;
    private int     maxRetries;
    private String  errorMessage;
    private Instant failedAt;
}
