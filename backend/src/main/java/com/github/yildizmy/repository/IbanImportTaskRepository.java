package com.github.yildizmy.repository;

import com.github.yildizmy.domain.entity.IbanImportTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface IbanImportTaskRepository extends JpaRepository<IbanImportTask, Long> {

    List<IbanImportTask> findByUserIdOrderByCreatedAtDesc(Long userId);
}
