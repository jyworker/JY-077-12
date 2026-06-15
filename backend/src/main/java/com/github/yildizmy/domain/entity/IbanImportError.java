package com.github.yildizmy.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "iban_import_error")
public class IbanImportError {

    @Id
    @GeneratedValue(
            strategy = GenerationType.SEQUENCE,
            generator = "iban_import_error_seq_gen"
    )
    @SequenceGenerator(
            name = "iban_import_error_seq_gen",
            sequenceName = "iban_import_error_seq",
            allocationSize = 1
    )
    private Long id;

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "line_number", nullable = false)
    private Long lineNumber;

    @Column(name = "line_content", length = 255)
    private String lineContent;

    @Column(name = "error_reason", length = 500)
    private String errorReason;
}
