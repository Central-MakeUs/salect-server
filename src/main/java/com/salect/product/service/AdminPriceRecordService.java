package com.salect.product.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.util.KoreanDate;
import com.salect.product.domain.Product;
import com.salect.product.domain.TruncatedName;
import com.salect.product.dto.AdminPriceRecordItemRequest;
import com.salect.product.dto.AdminPriceRecordRequest;
import com.salect.product.dto.AdminPriceRecordResponse;
import com.salect.product.repository.AdminPriceUpsertCount;
import com.salect.product.repository.PriceRecordRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영진이 관측한 가격을 상품·날짜마다 하나씩 등록한다. 회원이 담은 기록은 건드리지 않는다. */
@Service
@RequiredArgsConstructor
public class AdminPriceRecordService {

    private static final LocalDate FIRST_DAY = LocalDate.of(2020, 1, 1);

    private final ProductService productService;
    private final PriceRecordRepository priceRecordRepository;
    private final Clock clock;

    /** 하나라도 틀리면 전부 넣지 않는다. */
    @Transactional
    public AdminPriceRecordResponse register(AdminPriceRecordRequest request) {
        List<AdminPriceRecordItemRequest> items = request.items();
        validate(items);

        // 같은 가격을 동시에 넣으면 upsert가 기준으로 삼지 않는 유니크 제약(uk_price_records_product_source_day_price)에
        // 먼저 걸려 실패할 수 있어, 등록끼리는 차례로 처리한다. 회원의 담기는 이 잠금을 쓰지 않아 기다리지 않는다
        priceRecordRepository.lockAdminPrices();
        FoundProducts found =
                productService.findOrCreate(
                        items.stream()
                                .map(item -> new ProductCandidate(item.brand(), item.name()))
                                .toList());
        AdminPriceUpsertCount count =
                priceRecordRepository.upsertAdminPrices(
                        found.products().stream().map(Product::getId).toArray(Long[]::new),
                        items.stream()
                                .map(AdminPriceRecordItemRequest::salePrice)
                                .toArray(Integer[]::new),
                        items.stream()
                                .map(AdminPriceRecordItemRequest::couponPrice)
                                .toArray(Integer[]::new),
                        items.stream()
                                .map(AdminPriceRecordItemRequest::observedOn)
                                .toArray(LocalDate[]::new));
        return new AdminPriceRecordResponse(
                items.size(),
                found.createdCount(),
                count.getAddedCount(),
                count.getReplacedCount(),
                items.size() - count.getAddedCount() - count.getReplacedCount());
    }

    private void validate(List<AdminPriceRecordItemRequest> items) {
        LocalDate today = KoreanDate.of(clock.instant());
        boolean hasInvalidDate =
                items.stream()
                        .map(AdminPriceRecordItemRequest::observedOn)
                        .anyMatch(day -> day.isBefore(FIRST_DAY) || day.isAfter(today));
        // 어느 상품의 가격인지 알 수 없는 기록은 남기지 않는다
        boolean hasTruncatedName =
                items.stream()
                        .map(AdminPriceRecordItemRequest::name)
                        .anyMatch(TruncatedName::isTruncated);
        long distinctCount = items.stream().map(ProductDay::from).distinct().count();
        if (hasInvalidDate || hasTruncatedName || distinctCount < items.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
    }

    private record ProductDay(String brand, String name, LocalDate observedOn) {

        static ProductDay from(AdminPriceRecordItemRequest item) {
            return new ProductDay(item.brand(), item.name(), item.observedOn());
        }
    }
}
