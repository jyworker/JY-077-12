package com.github.yildizmy.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "iban_import_task")
public class IbanImportTask {

    @Id
    @GeneratedValue(
            strategy = GenerationType.SEQUENCE,
            generator = "iban_import_task_seq_gen"
    )
    @SequenceGenerator(
            name = "iban_import_task_seq_gen",
            sequenceName = "iban_import_task_seq",
            allocationSize = 1
    )
    private Long id;

    @Column(name = "file_name", length = 255, nullable = false)
    private String fileName;

    @Column(length = 20, nullable = false)
    private String status;

    @Column(name = "total_lines", nullable = false)
    private Long totalLines = 0L;

    @Column(name = "processed_lines", nullable = false)
    private Long processedLines = 0L;

    @Column(name = "success_count", nullable = false)
    private Long successCount = 0L;

    @Column(name = "error_count", nullable = false)
    private Long errorCount = 0L;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;
}
