package com.payflow.merchant.repo;

import com.payflow.merchant.domain.Enums;
import com.payflow.merchant.domain.PortalUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<PortalUser, UUID> {
    Optional<PortalUser> findByEmail(String email);
    boolean existsByEmail(String email);
    boolean existsByRole(Enums.Role role);
    List<PortalUser> findByMerchantIdIn(Collection<String> merchantIds);
    Page<PortalUser> findByRole(Enums.Role role, Pageable pageable);
}
