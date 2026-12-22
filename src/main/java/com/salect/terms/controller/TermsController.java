package com.salect.terms.controller;

import com.salect.terms.dto.TermsResponse;
import com.salect.terms.service.TermsService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class TermsController implements TermsApiDocs {

    private final TermsService termsService;

    @Override
    @GetMapping("/api/v1/terms")
    public List<TermsResponse> getTerms() {
        return termsService.getCurrentTerms();
    }
}
