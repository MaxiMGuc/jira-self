package com.defectflow.bug;

import com.defectflow.user.User;

import java.time.Instant;

public record BugHistoryResponse(
        Long id,
        String eventType,
        String fieldName,
        String oldValue,
        String newValue,
        Long actorId,
        String actorName,
        Instant createdAt
) {

    public static BugHistoryResponse from(BugHistory history) {
        User actor = history.getActor();
        return new BugHistoryResponse(
                history.getId(),
                history.getEventType(),
                history.getFieldName(),
                history.getOldValue(),
                history.getNewValue(),
                actor.getId(),
                actor.getFullName(),
                history.getCreatedAt()
        );
    }
}
