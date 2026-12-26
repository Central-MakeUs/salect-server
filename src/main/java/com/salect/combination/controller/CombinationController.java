package com.salect.combination.controller;

import com.salect.combination.dto.CombinationPreviewRequest;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.combination.dto.SampleCombinationRequest;
import com.salect.combination.dto.SampleCombinationsResponse;
import com.salect.combination.service.CombinationPreviewService;
import com.salect.combination.service.CombinationService;
import com.salect.combination.service.SampleCombinationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CombinationController implements CombinationApiDocs {

    private final CombinationService combinationService;
    private final CombinationPreviewService previewService;
    private final SampleCombinationService sampleService;

    @Override
    @GetMapping("/api/v1/combinations/recommendations")
    public CombinationRecommendationsResponse getCombinationRecommendations(
            @AuthenticationPrincipal Long userId) {
        return combinationService.recommend(userId);
    }

    @Override
    @PostMapping("/api/v1/combinations/preview")
    public CombinationPreviewResponse previewCombination(
            @AuthenticationPrincipal Long userId,
            @RequestBody @Valid CombinationPreviewRequest request) {
        return previewService.preview(userId, request.wishlistItemIds());
    }

    @Override
    @PostMapping("/api/v1/combinations/sample")
    public SampleCombinationsResponse calculateSampleCombinations(
            @RequestBody @Valid SampleCombinationRequest request) {
        return sampleService.recommend(request.items());
    }
}
