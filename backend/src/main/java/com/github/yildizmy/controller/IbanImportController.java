package com.github.yildizmy.controller;

import com.github.yildizmy.dto.response.IbanImportErrorRecord;
import com.github.yildizmy.dto.response.IbanImportProgressResponse;
import com.github.yildizmy.dto.response.IbanImportStartResponse;
import com.github.yildizmy.service.IbanImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/iban-import")
@RequiredArgsConstructor
public class IbanImportController {

    private final IbanImportService ibanImportService;

    @PreAuthorize("hasRole(T(com.github.yildizmy.domain.enums.RoleType).ROLE_USER)")
    @PostMapping("/upload")
    public ResponseEntity<IbanImportStartResponse> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("userId") Long userId) {
        final IbanImportStartResponse response = ibanImportService.startImport(file, userId);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @PreAuthorize("hasRole(T(com.github.yildizmy.domain.enums.RoleType).ROLE_USER)")
    @GetMapping("/{taskId}/progress")
    public ResponseEntity<IbanImportProgressResponse> getProgress(@PathVariable Long taskId) {
        final IbanImportProgressResponse response = ibanImportService.getProgress(taskId);
        return ResponseEntity.ok(response);
    }

    @PreAuthorize("hasRole(T(com.github.yildizmy.domain.enums.RoleType).ROLE_USER)")
    @GetMapping("/{taskId}/errors")
    public ResponseEntity<List<IbanImportErrorRecord>> getErrors(@PathVariable Long taskId) {
        final List<IbanImportErrorRecord> errors = ibanImportService.getErrorRecords(taskId);
        return ResponseEntity.ok(errors);
    }

    @PreAuthorize("hasRole(T(com.github.yildizmy.domain.enums.RoleType).ROLE_USER)")
    @GetMapping("/{taskId}/errors/download")
    public ResponseEntity<byte[]> downloadErrorReport(@PathVariable Long taskId) {
        final String csv = ibanImportService.generateErrorReportCsv(taskId);
        final byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"iban-import-errors-" + taskId + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv"))
                .contentLength(bytes.length)
                .body(bytes);
    }

    @PreAuthorize("hasRole(T(com.github.yildizmy.domain.enums.RoleType).ROLE_USER)")
    @PostMapping("/{taskId}/rollback")
    public ResponseEntity<Void> rollbackImport(@PathVariable Long taskId) {
        ibanImportService.rollbackImport(taskId);
        return ResponseEntity.ok().build();
    }
}
