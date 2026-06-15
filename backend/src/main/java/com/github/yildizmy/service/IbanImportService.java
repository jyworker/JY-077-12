package com.github.yildizmy.service;

import com.github.yildizmy.domain.entity.IbanImportTask;
import com.github.yildizmy.domain.enums.ImportStatus;
import com.github.yildizmy.dto.response.IbanImportErrorRecord;
import com.github.yildizmy.dto.response.IbanImportProgressResponse;
import com.github.yildizmy.dto.response.IbanImportStartResponse;
import com.github.yildizmy.exception.NoSuchElementFoundException;
import com.github.yildizmy.repository.IbanImportErrorRepository;
import com.github.yildizmy.repository.IbanImportTaskRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class IbanImportService {

    private final IbanImportTaskRepository taskRepository;
    private final IbanImportErrorRepository errorRepository;
    private final IbanImportProcessor ibanImportProcessor;

    @Transactional
    public IbanImportStartResponse startImport(MultipartFile file, Long userId) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Import file cannot be empty");
        }

        IbanImportTask task = new IbanImportTask();
        task.setFileName(file.getOriginalFilename());
        task.setStatus(ImportStatus.PENDING.name());
        task.setTotalLines(0L);
        task.setProcessedLines(0L);
        task.setSuccessCount(0L);
        task.setErrorCount(0L);
        task.setUserId(userId);
        task.setCreatedAt(LocalDateTime.now());
        task = taskRepository.save(task);

        ibanImportProcessor.processFileAsync(task.getId(), file);

        return IbanImportStartResponse.builder()
                .taskId(task.getId())
                .status(task.getStatus())
                .build();
    }

    @Transactional(readOnly = true)
    public IbanImportProgressResponse getProgress(Long taskId) {
        IbanImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new NoSuchElementFoundException("Import task not found"));

        long total = task.getTotalLines() > 0 ? task.getTotalLines() : task.getProcessedLines();
        int percentage = total > 0 ? (int) ((task.getProcessedLines() * 100) / total) : 0;

        return IbanImportProgressResponse.builder()
                .taskId(task.getId())
                .status(task.getStatus())
                .totalLines(task.getTotalLines())
                .processedLines(task.getProcessedLines())
                .successCount(task.getSuccessCount())
                .errorCount(task.getErrorCount())
                .progressPercentage(percentage)
                .errorMessage(task.getErrorMessage())
                .build();
    }

    @Transactional(readOnly = true)
    public List<IbanImportErrorRecord> getErrorRecords(Long taskId) {
        if (!taskRepository.existsById(taskId)) {
            throw new NoSuchElementFoundException("Import task not found");
        }
        return errorRepository.findByTaskIdOrderByLineNumberAsc(taskId).stream()
                .map(e -> IbanImportErrorRecord.builder()
                        .lineNumber(e.getLineNumber())
                        .lineContent(e.getLineContent())
                        .errorReason(e.getErrorReason())
                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public String generateErrorReportCsv(Long taskId) {
        List<IbanImportErrorRecord> records = getErrorRecords(taskId);
        StringBuilder sb = new StringBuilder();
        sb.append("Line Number,Line Content,Error Reason\n");
        for (IbanImportErrorRecord r : records) {
            sb.append(r.lineNumber()).append(",")
              .append(escapeCsv(r.lineContent())).append(",")
              .append(escapeCsv(r.errorReason())).append("\n");
        }
        return sb.toString();
    }

    @Transactional
    public void rollbackImport(Long taskId) {
        IbanImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new NoSuchElementFoundException("Import task not found"));

        if (ImportStatus.COMPLETED.name().equals(task.getStatus())) {
            task.setStatus(ImportStatus.ROLLED_BACK.name());
            task.setFinishedAt(LocalDateTime.now());
            taskRepository.save(task);
            log.info("IBAN import task {} rolled back", taskId);
        }
    }

    private String escapeCsv(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
