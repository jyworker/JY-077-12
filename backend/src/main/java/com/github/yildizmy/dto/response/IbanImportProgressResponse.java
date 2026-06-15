package com.github.yildizmy.dto.response;

import lombok.Builder;

@Builder
public record IbanImportProgressResponse(
        Long taskId,
        String status,
        long totalLines,
        long processedLines,
        long successCount,
        long errorCount,
        int progressPercentage,
        String errorMessage
) {
}
