package com.salect.combination.controller;

import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.combination.service.CombinationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CombinationController implements CombinationApiDocs {

    private final CombinationService combinationService;

    @Override
    @GetMapping("/api/v1/combinations/recommendations")
    public CombinationRecommendationsResponse getCombinationRecommendations(
            @AuthenticationPrincipal Long userId) {
        return combinationService.recommend(userId);
    }
}
