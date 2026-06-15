package com.github.yildizmy.repository;

import com.github.yildizmy.domain.entity.IbanImportError;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface IbanImportErrorRepository extends JpaRepository<IbanImportError, Long> {

    List<IbanImportError> findByTaskIdOrderByLineNumberAsc(Long taskId);

    long countByTaskId(Long taskId);
}
