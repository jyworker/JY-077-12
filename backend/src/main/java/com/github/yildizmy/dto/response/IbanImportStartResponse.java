package com.github.yildizmy.dto.response;

import lombok.Builder;

@Builder
public record IbanImportStartResponse(Long taskId, String status) {
}
