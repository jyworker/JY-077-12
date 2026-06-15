package com.github.yildizmy.service;

import com.github.yildizmy.domain.entity.IbanImportError;
import com.github.yildizmy.domain.entity.IbanImportTask;
import com.github.yildizmy.domain.entity.Wallet;
import com.github.yildizmy.domain.enums.ImportStatus;
import com.github.yildizmy.repository.IbanImportErrorRepository;
import com.github.yildizmy.repository.IbanImportTaskRepository;
import com.github.yildizmy.repository.UserRepository;
import com.github.yildizmy.repository.WalletRepository;
import com.github.yildizmy.validator.IbanValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.github.yildizmy.common.Constants.IBAN_MAX_SIZE;
import static com.github.yildizmy.common.Constants.IBAN_MIN_SIZE;

@Slf4j
@Component
@RequiredArgsConstructor
public class IbanImportProcessor {

    private final IbanImportTaskRepository taskRepository;
    private final IbanImportErrorRepository errorRepository;
    private final WalletRepository walletRepository;
    private final UserRepository userRepository;
    private final IbanValidator ibanValidator;

    private static final int BATCH_SIZE = 500;

    @Async("ibanImportExecutor")
    public void processFileAsync(Long taskId, MultipartFile file) {
        IbanImportTask task = taskRepository.findById(taskId).orElseThrow();
        task.setStatus(ImportStatus.PROCESSING.name());
        task = taskRepository.save(task);

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {

            String line;
            long lineNumber = 0;
            long totalCount = 0;
            long successCount = 0;
            long errorCount = 0;
            List<Wallet> batchWallets = new ArrayList<>(BATCH_SIZE);
            List<IbanImportError> batchErrors = new ArrayList<>();

            while ((line = reader.readLine()) != null) {
                lineNumber++;
                totalCount++;

                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }

                String[] parts = trimmed.split("[,;\\t]", -1);
                String iban = parts[0].trim();
                String name = parts.length > 1 ? parts[1].trim() : "Imported Wallet";
                BigDecimal balance = parts.length > 2
                        ? new BigDecimal(parts[2].trim())
                        : BigDecimal.ZERO;

                String validationError = validateIban(iban);
                if (validationError != null) {
                    errorCount++;
                    batchErrors.add(buildError(taskId, lineNumber, trimmed, validationError));
                } else if (walletRepository.existsByIbanIgnoreCase(iban)) {
                    errorCount++;
                    batchErrors.add(buildError(taskId, lineNumber, trimmed,
                            "IBAN already exists: " + iban));
                } else {
                    Wallet wallet = new Wallet();
                    wallet.setIban(iban);
                    wallet.setName(name);
                    wallet.setBalance(balance);
                    wallet.setUser(userRepository.getReferenceById(task.getUserId()));
                    batchWallets.add(wallet);
                    successCount++;
                }

                if (batchWallets.size() >= BATCH_SIZE || batchErrors.size() >= BATCH_SIZE) {
                    persistBatch(taskId, batchWallets, batchErrors, successCount, errorCount);
                    batchWallets.clear();
                    batchErrors.clear();
                }

                if (lineNumber % BATCH_SIZE == 0) {
                    updateProgress(taskId, totalCount, successCount, errorCount);
                }
            }

            if (!batchWallets.isEmpty() || !batchErrors.isEmpty()) {
                persistBatch(taskId, batchWallets, batchErrors, successCount, errorCount);
                batchWallets.clear();
                batchErrors.clear();
            }

            task = taskRepository.findById(taskId).orElseThrow();
            task.setTotalLines(totalCount);
            task.setProcessedLines(totalCount);
            task.setSuccessCount(successCount);
            task.setErrorCount(errorCount);
            task.setStatus(ImportStatus.COMPLETED.name());
            task.setFinishedAt(LocalDateTime.now());
            taskRepository.save(task);

            log.info("IBAN import task {} completed: total={}, success={}, errors={}",
                    taskId, totalCount, successCount, errorCount);

        } catch (Exception e) {
            log.error("IBAN import task {} failed", taskId, e);
            handleFailure(taskId, e.getMessage());
        }
    }

    private String validateIban(String iban) {
        if (iban == null || iban.isBlank()) {
            return "IBAN is empty";
        }
        String trimmed = iban.trim();
        if (trimmed.length() < IBAN_MIN_SIZE || trimmed.length() > IBAN_MAX_SIZE) {
            return "IBAN length must be between " + IBAN_MIN_SIZE + " and " + IBAN_MAX_SIZE;
        }
        if (!trimmed.matches("^[A-Z]{2}[0-9]{2}[A-Z0-9]+$")) {
            return "IBAN format is invalid";
        }
        if (!ibanValidator.isValid(trimmed, null)) {
            return "IBAN checksum validation failed";
        }
        return null;
    }

    @Transactional
    public void persistBatch(Long taskId, List<Wallet> wallets, List<IbanImportError> errors,
                             long successCount, long errorCount) {
        if (!wallets.isEmpty()) {
            try {
                walletRepository.saveAll(wallets);
                walletRepository.flush();
            } catch (Exception e) {
                log.warn("Batch persist failed for task {}, rolling back {} wallets: {}",
                        taskId, wallets.size(), e.getMessage());
                for (Wallet w : wallets) {
                    IbanImportError err = new IbanImportError();
                    err.setTaskId(taskId);
                    err.setLineNumber(-1L);
                    err.setLineContent(w.getIban());
                    err.setErrorReason("Database persist failed: " + e.getMessage());
                    errors.add(err);
                }
                IbanImportTask task = taskRepository.findById(taskId).orElseThrow();
                task.setSuccessCount(successCount - wallets.size());
                task.setErrorCount(errorCount + wallets.size());
                taskRepository.save(task);
            }
        }
        if (!errors.isEmpty()) {
            errorRepository.saveAll(errors);
            errorRepository.flush();
        }
    }

    @Transactional
    public void updateProgress(Long taskId, long processed, long success, long errors) {
        IbanImportTask task = taskRepository.findById(taskId).orElseThrow();
        task.setProcessedLines(processed);
        task.setSuccessCount(success);
        task.setErrorCount(errors);
        taskRepository.save(task);
    }

    @Transactional
    public void handleFailure(Long taskId, String errorMessage) {
        IbanImportTask task = taskRepository.findById(taskId).orElseThrow();
        task.setStatus(ImportStatus.FAILED.name());
        task.setFinishedAt(LocalDateTime.now());
        task.setErrorMessage(errorMessage);
        taskRepository.save(task);
    }

    private IbanImportError buildError(Long taskId, long lineNumber, String content, String reason) {
        IbanImportError error = new IbanImportError();
        error.setTaskId(taskId);
        error.setLineNumber(lineNumber);
        error.setLineContent(content.length() > 255 ? content.substring(0, 255) : content);
        error.setErrorReason(reason.length() > 500 ? reason.substring(0, 500) : reason);
        return error;
    }
}
