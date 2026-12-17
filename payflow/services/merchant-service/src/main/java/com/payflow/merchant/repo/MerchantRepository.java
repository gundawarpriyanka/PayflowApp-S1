package com.payflow.merchant.repo;

import com.payflow.merchant.domain.Enums;
import com.payflow.merchant.domain.Merchant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface MerchantRepository extends JpaRepository<Merchant, String>, JpaSpecificationExecutor<Merchant> {
    long countByStatus(Enums.MerchantStatus status);
}
