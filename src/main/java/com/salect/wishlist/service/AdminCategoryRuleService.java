package com.salect.wishlist.service;

import com.salect.wishlist.dto.AdminCategoryRuleRequest;
import com.salect.wishlist.dto.AdminCategoryRuleResponse;
import com.salect.wishlist.repository.RegisteredCategoryRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영진이 분류 규칙을 통째로 바꾼다. 이미 담은 상품의 분류는 바꾸지 않는다. */
@Service
@RequiredArgsConstructor
public class AdminCategoryRuleService {

    private final RegisteredCategoryRuleRepository ruleRepository;

    @Transactional
    public AdminCategoryRuleResponse replaceAll(AdminCategoryRuleRequest request) {
        // 잠근 뒤에 지워야, 동시에 온 요청의 규칙과 섞이지 않는다
        ruleRepository.lockAll();
        ruleRepository.deleteAllInBatch();
        ruleRepository.saveAll(request.toRules());
        return new AdminCategoryRuleResponse(
                request.models().size(), request.brands().size(), request.words().size());
    }
}
