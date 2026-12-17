package com.payflow.merchant.repo;

import com.payflow.merchant.domain.DevMail;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DevMailRepository extends JpaRepository<DevMail, Long> {
    List<DevMail> findTop20ByToEmailOrderByCreatedAtDescIdDesc(String toEmail);
    List<DevMail> findTop20ByOrderByCreatedAtDescIdDesc();
}
