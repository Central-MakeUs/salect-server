package com.salect.combination.controller;

import com.salect.combination.dto.CombinationPreviewRequest;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.combination.dto.SampleCombinationRequest;
import com.salect.combination.dto.SampleCombinationsResponse;
import com.salect.combination.dto.SavedCombinationCreateRequest;
import com.salect.combination.dto.SavedCombinationItemsUpdateRequest;
import com.salect.combination.dto.SavedCombinationResponse;
import com.salect.combination.dto.SavedCombinationsResponse;
import com.salect.combination.service.CombinationPreviewService;
import com.salect.combination.service.CombinationService;
import com.salect.combination.service.SampleCombinationService;
import com.salect.combination.service.SavedCombinationResult;
import com.salect.combination.service.SavedCombinationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CombinationController implements CombinationApiDocs {

    private final CombinationService combinationService;
    private final CombinationPreviewService previewService;
    private final SampleCombinationService sampleService;
    private final SavedCombinationService savedCombinationService;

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

    @Override
    @PostMapping("/api/v1/combinations")
    public ResponseEntity<SavedCombinationResponse> saveCombination(
            @AuthenticationPrincipal Long userId,
            @RequestBody @Valid SavedCombinationCreateRequest request) {
        SavedCombinationResult result =
                savedCombinationService.save(userId, request.kind(), request.wishlistItemIds());
        return ResponseEntity.status(result.isCreated() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.combination());
    }

    @Override
    @GetMapping("/api/v1/combinations")
    public SavedCombinationsResponse getSavedCombinations(@AuthenticationPrincipal Long userId) {
        return savedCombinationService.getCombinations(userId);
    }

    @Override
    @PutMapping("/api/v1/combinations/{combinationId}/items")
    public SavedCombinationResponse changeSavedCombinationItems(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long combinationId,
            @RequestBody @Valid SavedCombinationItemsUpdateRequest request) {
        return savedCombinationService.changeItems(
                userId, combinationId, request.wishlistItemIds(), request.isCheaperCombination());
    }

    @Override
    @DeleteMapping("/api/v1/combinations/{combinationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSavedCombination(
            @AuthenticationPrincipal Long userId, @PathVariable Long combinationId) {
        savedCombinationService.delete(userId, combinationId);
    }
}
