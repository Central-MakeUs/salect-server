package com.salect.product.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.util.KoreanDate;
import com.salect.product.domain.Product;
import com.salect.product.domain.TruncatedName;
import com.salect.product.dto.AdminPriceRecordItemRequest;
import com.salect.product.dto.AdminPriceRecordRequest;
import com.salect.product.dto.AdminPriceRecordResponse;
import com.salect.product.repository.PriceRecordRepository;
import com.salect.product.repository.WrittenAdminPrice;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영진이 관측한 가격을 상품·날짜마다 하나씩 등록하고 상품의 최근 가격에 반영한다. 회원이 담은 기록은 건드리지 않는다. */
@Service
@RequiredArgsConstructor
public class AdminPriceRecordService {

    private static final LocalDate FIRST_DAY = LocalDate.of(2020, 1, 1);

    private final ProductService productService;
    private final PriceRecordRepository priceRecordRepository;
    private final LatestPriceService latestPriceService;
    private final Clock clock;

    /** 하나라도 틀리면 전부 넣지 않는다. */
    @Transactional
    public AdminPriceRecordResponse register(AdminPriceRecordRequest request) {
        List<AdminPriceRecordItemRequest> items = request.items();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        validate(items, KoreanDate.of(now));

        // 같은 가격을 동시에 넣으면 upsert가 기준으로 삼지 않는 유니크 제약(uk_price_records_product_source_day_price)에
        // 먼저 걸려 실패할 수 있어, 등록끼리는 차례로 처리한다. 회원의 담기는 이 잠금을
        // 기다리지 않는다. 다만 아래에서 최근 가격(product_prices)을 쓴 뒤 커밋할 때까지는 같은 상품의 최근 가격을 쓰는 담기가 기다린다
        priceRecordRepository.lockAdminPrices();
        FoundProducts found =
                productService.findOrCreate(
                        items.stream().map(AdminPriceRecordService::toCandidate).toList());
        List<WrittenAdminPrice> written =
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
        Map<Boolean, List<WrittenAdminPrice>> byAdded =
                written.stream()
                        .collect(
                                Collectors.partitioningBy(
                                        price -> price.getPreviousSalePrice() == null));
        List<WrittenAdminPrice> added = byAdded.get(true);
        List<WrittenAdminPrice> replaced = byAdded.get(false);
        // 같은 파일을 다시 보냈을 때 그 사이 회원이 본 가격을 덮지 않도록, 넣거나 바꾼 것만 반영한다
        latestPriceService.updateByAdmin(
                added.stream().map(price -> toObserved(price, now)).toList(),
                replaced.stream().map(AdminPriceRecordService::toCorrected).toList());
        return new AdminPriceRecordResponse(
                items.size(),
                found.createdCount(),
                added.size(),
                replaced.size(),
                items.size() - written.size());
    }

    private static ProductCandidate toCandidate(AdminPriceRecordItemRequest item) {
        return new ProductCandidate(item.brand(), item.name());
    }

    private static CorrectedPrice toCorrected(WrittenAdminPrice price) {
        return new CorrectedPrice(
                price.getProductId(),
                price.getPreviousSalePrice(),
                price.getSalePrice(),
                price.getObservedOn());
    }

    // 관측한 시각은 받지 않는다. 지난 날은 그날의 회원 캡처보다 앞선 것으로 보아, 더 나중에 본 가격을 덮지 않게 한다
    private static ObservedPrice toObserved(WrittenAdminPrice price, Instant now) {
        LocalDate observedOn = price.getObservedOn();
        return new ObservedPrice(
                price.getProductId(),
                price.getSalePrice(),
                observedOn.equals(KoreanDate.of(now)) ? now : KoreanDate.startOf(observedOn));
    }

    private void validate(List<AdminPriceRecordItemRequest> items, LocalDate today) {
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

    private record ProductDay(ProductIdentity product, LocalDate observedOn) {

        static ProductDay from(AdminPriceRecordItemRequest item) {
            return new ProductDay(toCandidate(item).identity(), item.observedOn());
        }
    }
}
