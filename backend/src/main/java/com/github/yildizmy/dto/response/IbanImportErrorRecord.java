package com.github.yildizmy.dto.response;

import lombok.Builder;

@Builder
public record IbanImportErrorRecord(
        long lineNumber,
        String lineContent,
        String errorReason
) {
}
