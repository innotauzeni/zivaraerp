package com.elearning.payment.gateway;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentGatewayRepository extends JpaRepository<PaymentGateway, Long> {
    List<PaymentGateway> findAllByOrderBySortOrderAscNameAsc();

    List<PaymentGateway> findByEnabledTrueOrderBySortOrderAscNameAsc();

    Optional<PaymentGateway> findByCode(String code);

    boolean existsByCode(String code);
}
