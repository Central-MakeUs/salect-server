package com.salect.terms.repository;

import com.salect.terms.domain.TermsAgreement;
import com.salect.terms.domain.TermsType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TermsAgreementRepository extends JpaRepository<TermsAgreement, Long> {

    List<TermsAgreement> findByUserIdOrderByAgreedAtDescIdDesc(Long userId);

    boolean existsByUserIdAndTypeAndVersion(Long userId, TermsType type, String version);

    @Modifying
    @Query("delete from TermsAgreement a where a.userId = :userId")
    void deleteByUser(Long userId);
}
