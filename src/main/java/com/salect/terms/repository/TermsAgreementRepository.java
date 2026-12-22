package com.salect.terms.repository;

import com.salect.terms.domain.TermsAgreement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TermsAgreementRepository extends JpaRepository<TermsAgreement, Long> {

    @Modifying
    @Query("delete from TermsAgreement a where a.userId = :userId")
    void deleteByUser(Long userId);
}
