package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.salect.coupon.service.OwnedCouponService;
import com.salect.event.service.CartCouponService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.domain.PriceReliability;
import com.salect.product.service.ProductService;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.PriceChangeResponse;
import com.salect.wishlist.dto.PriceComparisonResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import jakarta.persistence.EntityManagerFactory;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 담기·목록·수정·삭제 규칙을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistServiceTest {

    private static final Instant CAPTURED_AT = Instant.parse("2026-12-20T05:12:00Z");
    private static final PriceComparisonResponse INSUFFICIENT =
            new PriceComparisonResponse(PriceReliability.INSUFFICIENT, null, null, null);

    @Autowired private WishlistService wishlistService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-23T03:00:00Z"));
        userId = createUser();
        otherUserId = createUser();
    }

    @Test
    @DisplayName("담은 상품이 ADDED로 오고 목록에 그대로 보인다")
    void add_newItem_appearsInList() {
        WishlistAddResult result =
                add(
                        new WishlistAddItemRequest(
                                "브랜드",
                                "Hoodie Navy",
                                ProductCategory.TOP,
                                "후드·맨투맨",
                                76_300,
                                68_670,
                                CAPTURED_AT,
                                false,
                                false));

        WishlistItemResponse expected =
                new WishlistItemResponse(
                        result.item().id(),
                        "브랜드",
                        "Hoodie Navy",
                        ProductCategory.TOP,
                        "후드·맨투맨",
                        76_300,
                        68_670,
                        0,
                        68_670,
                        null,
                        false,
                        CAPTURED_AT,
                        INSUFFICIENT,
                        null,
                        "Navy",
                        null);
        assertThat(result)
                .isEqualTo(new WishlistAddResult(WishlistAddStatus.ADDED, null, expected, null));
        assertThat(items(userId)).containsExactly(expected);
        assertThat(items(otherUserId)).isEmpty();
    }

    @Test
    @DisplayName("같은 요청을 다시 보내면 ALREADY_IN이고 항목과 가격 기록이 늘지 않는다")
    void add_sameRequestTwice_addsNothing() {
        WishlistAddItemRequest request = item("브랜드", "Hoodie", 50_000, CAPTURED_AT);
        WishlistAddResult first = add(request);

        WishlistAddResult second = add(request);

        assertThat(second)
                .isEqualTo(
                        new WishlistAddResult(
                                WishlistAddStatus.ALREADY_IN, null, first.item(), null));
        assertThat(count("products")).isEqualTo(1);
        assertThat(count("wishlist_items")).isEqualTo(1);
        assertThat(count("price_records")).isEqualTo(1);
    }

    @Test
    @DisplayName("상품명의 색이 다르면 두 개, 색이 없는 같은 이름이면 한 개로 담고 결과는 요청 순서다")
    void add_colorInName_decidesSameProduct() {
        List<WishlistAddResult> results =
                add(
                        userId,
                        item("브랜드", "Hoodie Navy", 50_000, CAPTURED_AT),
                        item("브랜드", "Hoodie Black", 50_000, CAPTURED_AT),
                        item("브랜드", "Cap", 20_000, CAPTURED_AT),
                        item("브랜드", "Cap", 20_000, CAPTURED_AT));

        assertThat(results)
                .extracting(result -> result.status() + " " + result.item().name())
                .containsExactly(
                        "ADDED Hoodie Navy", "ADDED Hoodie Black", "ADDED Cap", "ALREADY_IN Cap");
        assertThat(count("wishlist_items")).isEqualTo(3);
        assertThat(count("products")).isEqualTo(3);
    }

    @Test
    @DisplayName("앞뒤 공백과 이어진 공백만 다르면 같은 상품이고 정리한 이름을 저장한다")
    void add_whitespaceDiffers_isSameProduct() {
        add(item(" 브랜드  A ", "  Zip \t Hoodie　Navy ", 50_000, CAPTURED_AT));

        WishlistAddResult result = add(item("브랜드 A", "Zip Hoodie Navy", 50_000, CAPTURED_AT));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.item().brand()).isEqualTo("브랜드 A");
        assertThat(result.item().name()).isEqualTo("Zip Hoodie Navy");
    }

    @Test
    @DisplayName("브랜드가 없는 상품은 브랜드 없는 것끼리만 같고, 빈 브랜드도 없는 것으로 본다")
    void add_withoutBrand_matchesOnlyWithoutBrand() {
        add(item(null, "Hoodie", 50_000, CAPTURED_AT));

        assertThat(add(item(" ", "Hoodie", 50_000, CAPTURED_AT)).status())
                .isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(add(item("브랜드", "Hoodie", 50_000, CAPTURED_AT)).status())
                .isEqualTo(WishlistAddStatus.ADDED);
    }

    @Test
    @DisplayName("더 나중 캡처는 가격을 바꾸고 이전 판매가를 알려 주며, 고친 이름·메모·고정과 담은 시각은 그대로다")
    void add_newerCapture_updatesPriceOnly() {
        Long itemId = add(item("브랜드", "Hoodie", 52_000, 50_000, CAPTURED_AT)).item().id();
        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest("내 후드", null, "네이비", true, null));

        WishlistAddResult result =
                add(item("브랜드", "Hoodie", 49_000, 47_000, CAPTURED_AT.plusSeconds(1)));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isEqualTo(52_000);
        assertThat(result.item())
                .isEqualTo(
                        new WishlistItemResponse(
                                itemId,
                                "브랜드",
                                "내 후드",
                                ProductCategory.TOP,
                                null,
                                49_000,
                                47_000,
                                0,
                                47_000,
                                "네이비",
                                true,
                                CAPTURED_AT,
                                new PriceComparisonResponse(
                                        PriceReliability.OBSERVED,
                                        52_000,
                                        LocalDate.parse("2026-12-20"),
                                        6),
                                null,
                                null,
                                new PriceChangeResponse(
                                        52_000, -3_000, CAPTURED_AT.plusSeconds(1))));
        assertThat(items(userId)).containsExactly(result.item());
    }

    @Test
    @DisplayName("더 이른 캡처는 내 가격을 바꾸지 않지만 그날의 가격 기록으로는 남는다")
    void add_olderCapture_keepsPrice() {
        add(item("브랜드", "Hoodie", 49_000, CAPTURED_AT));

        WishlistAddResult result =
                add(item("브랜드", "Hoodie", 52_000, CAPTURED_AT.minus(Duration.ofDays(1))));

        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().salePrice()).isEqualTo(49_000);
        assertThat(count("price_records")).isEqualTo(2);
    }

    @Test
    @DisplayName("판매가는 같고 쿠폰가만 바뀌면 쿠폰가를 바꾸고 이전 판매가는 비운다")
    void add_onlyCouponChanged_hasNoPreviousSalePrice() {
        add(item("브랜드", "Hoodie", 50_000, 45_000, CAPTURED_AT));

        WishlistAddResult result =
                add(item("브랜드", "Hoodie", 50_000, null, CAPTURED_AT.plusSeconds(1)));

        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().couponPrice()).isNull();
    }

    @Test
    @DisplayName("미래에 캡처했다고 하면 서버 시각으로 보아, 그 뒤의 캡처가 가격을 바꿀 수 있다")
    void add_futureCapture_usesServerTime() {
        Instant now = clock.instant();
        WishlistAddResult first =
                add(item("브랜드", "Hoodie", 50_000, now.plus(Duration.ofDays(365))));
        clock.advance(Duration.ofMinutes(1));

        WishlistAddResult second = add(item("브랜드", "Hoodie", 40_000, clock.instant()));

        assertThat(first.item().addedAt()).isEqualTo(now);
        assertThat(second.previousSalePrice()).isEqualTo(50_000);
    }

    @Test
    @DisplayName("가격 기록의 날짜는 한국 날짜이고, 같은 날 같은 가격은 다른 회원이 담아도 한 건이다")
    void add_priceRecord_isOncePerKoreanDay() {
        Instant beforeMidnight = Instant.parse("2026-12-20T14:59:59Z");
        add(item("브랜드", "Hoodie", 50_000, beforeMidnight));
        add(otherUserId, item("브랜드", "Hoodie", 50_000, beforeMidnight.minusSeconds(60)));
        add(item("브랜드", "Hoodie", 50_000, beforeMidnight.plusSeconds(1)));

        assertThat(
                        jdbc.queryForList(
                                "select captured_on::text as day, sale_price, source"
                                        + " from price_records order by captured_on"))
                .containsExactly(
                        Map.of("day", "2026-12-20", "sale_price", 50_000, "source", "USER_CAPTURE"),
                        Map.of(
                                "day",
                                "2026-12-21",
                                "sale_price",
                                50_000,
                                "source",
                                "USER_CAPTURE"));
    }

    @Test
    @DisplayName("직접 입력한 상품은 담기지만 가격 기록을 남기지 않는다")
    void add_manualInput_leavesNoPriceRecord() {
        WishlistAddResult result =
                add(
                        new WishlistAddItemRequest(
                                "브랜드",
                                "Hoodie",
                                null,
                                null,
                                50_000,
                                null,
                                CAPTURED_AT,
                                true,
                                false));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(count("price_records")).isZero();
    }

    @Test
    @DisplayName("price_records에는 회원·위시리스트 번호와 시각 컬럼이 없고 id는 무작위 값이다")
    void priceRecords_columns_cannotIdentifyUser() {
        assertThat(
                        jdbc.queryForList(
                                "select column_name || ' ' || data_type"
                                        + " from information_schema.columns"
                                        + " where table_name = 'price_records'",
                                String.class))
                .containsExactlyInAnyOrder(
                        "id uuid",
                        "product_id bigint",
                        "sale_price integer",
                        "coupon_price integer",
                        "source character varying",
                        "captured_on date");
        add(item("브랜드", "Hoodie", 50_000, CAPTURED_AT));
        assertThat(
                        jdbc.queryForObject(
                                "select uuid_extract_version(id) from price_records", int.class))
                .isEqualTo(4);
    }

    @Test
    @DisplayName("같은 상품이라도 분류는 회원마다 따로 저장해 다른 회원에게 보이지 않는다")
    void add_categoryOfOtherUser_isNotShared() {
        add(userId, categorized(ProductCategory.TOP, "니트", CAPTURED_AT));
        add(otherUserId, categorized(ProductCategory.BAG, "백팩", CAPTURED_AT));

        assertThat(count("products")).isEqualTo(1);
        assertCategory(items(userId).getFirst(), ProductCategory.TOP, "니트");
        assertCategory(items(otherUserId).getFirst(), ProductCategory.BAG, "백팩");
    }

    @Test
    @DisplayName("더 나중 캡처에 분류가 있으면 1·2단계를 함께 바꾸고, 2단계가 없으면 비운다")
    void add_newerCaptureWithCategory_replacesBothLevels() {
        add(categorized(ProductCategory.TOP, "니트", CAPTURED_AT));

        WishlistAddResult result =
                add(categorized(ProductCategory.BAG, null, CAPTURED_AT.plusSeconds(1)));

        assertCategory(result.item(), ProductCategory.BAG, null);
    }

    @Test
    @DisplayName("더 나중 캡처의 분류가 ETC면 가격만 바꾸고 기존 1·2단계 분류를 유지한다")
    void add_newerCaptureWithEtc_keepsCategory() {
        add(categorized(ProductCategory.TOP, "니트", CAPTURED_AT));

        WishlistAddResult result =
                add(
                        new WishlistAddItemRequest(
                                "브랜드",
                                "Hoodie",
                                ProductCategory.ETC,
                                "기타 이름",
                                40_000,
                                null,
                                CAPTURED_AT.plusSeconds(1),
                                false,
                                false));

        assertThat(result.item().salePrice()).isEqualTo(40_000);
        assertCategory(result.item(), ProductCategory.TOP, "니트");
    }

    @Test
    @DisplayName("같은 시각이거나 더 이른 캡처는 분류를 바꾸지 않는다")
    void add_notNewerCapture_keepsCategory() {
        add(categorized(ProductCategory.TOP, "니트", CAPTURED_AT));

        assertCategory(
                add(categorized(ProductCategory.BAG, "백팩", CAPTURED_AT)).item(),
                ProductCategory.TOP,
                "니트");
        assertCategory(
                add(categorized(ProductCategory.BAG, "백팩", CAPTURED_AT.minusSeconds(1))).item(),
                ProductCategory.TOP,
                "니트");
    }

    @Test
    @DisplayName("자모가 풀린 한글(NFD)과 합쳐진 한글(NFC)로 보낸 같은 이름은 한 상품이고 NFC로 저장한다")
    void add_unicodeFormDiffers_isSameProduct() {
        add(
                item(
                        Normalizer.normalize("브랜드", Normalizer.Form.NFD),
                        Normalizer.normalize("후드 집업", Normalizer.Form.NFD),
                        50_000,
                        CAPTURED_AT));

        WishlistAddResult result = add(item("브랜드", "후드 집업", 50_000, CAPTURED_AT));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.item().brand()).isEqualTo("브랜드");
        assertThat(result.item().name()).isEqualTo("후드 집업");
        assertThat(count("products")).isEqualTo(1);
    }

    @Test
    @DisplayName("이모지가 든 이름은 그대로 저장되고, 다시 담으면 같은 상품이다")
    void add_emojiName_isStoredAsIs() {
        add(item("브랜드", "Hoodie 😀", 50_000, CAPTURED_AT));

        assertThat(add(item("브랜드", "Hoodie 😀", 50_000, CAPTURED_AT)).status())
                .isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(items(userId).getFirst().name()).isEqualTo("Hoodie 😀");
    }

    @Test
    @DisplayName("담은 상품은 색만 다르면 가격 묶음 키가 같고, 브랜드가 다르면 다르고, 브랜드가 없으면 비어 있다")
    void add_newProducts_fillsPriceGroupKey() {
        add(
                userId,
                item("브랜드", "니트 블랙", 50_000, CAPTURED_AT),
                item("브랜드", "니트 네이비", 50_000, CAPTURED_AT),
                item("다른 브랜드", "니트 화이트", 50_000, CAPTURED_AT),
                item(null, "니트 그린", 50_000, CAPTURED_AT));

        assertThat(priceGroupKey("니트 블랙")).isNotNull().isEqualTo(priceGroupKey("니트 네이비"));
        assertThat(priceGroupKey("니트 화이트")).isNotNull().isNotEqualTo(priceGroupKey("니트 블랙"));
        assertThat(priceGroupKey("니트 그린")).isNull();
    }

    @Test
    @DisplayName("키가 빈 상품은 다시 담을 때 채워, 바로 기록을 합친다")
    void add_productWithoutKey_fillsKey() {
        add(
                otherUserId,
                item("브랜드", "니트 블랙", 60_000, CAPTURED_AT),
                item("브랜드", "니트 화이트", 40_000, CAPTURED_AT));
        jdbc.update("update products set price_group_key = null where name = '니트 블랙'");

        WishlistAddResult result = add(item("브랜드", "니트 블랙", 60_000, CAPTURED_AT));

        assertThat(priceGroupKey("니트 블랙")).isNotNull().isEqualTo(priceGroupKey("니트 화이트"));
        assertThat(result.item().priceComparison().lowestPrice()).isEqualTo(40_000);
    }

    @Test
    @DisplayName("키가 이미 있으면 지금 규칙과 달라도 그대로 두고, 브랜드가 없는 상품은 빈 채로 둔다")
    void add_productsNotToFill_keepsRows() {
        WishlistAddItemRequest[] items = {
            item("브랜드", "니트 블랙", 60_000, CAPTURED_AT),
            item("브랜드", "니트 네이비", 50_000, CAPTURED_AT),
            item(null, "니트 그린", 50_000, CAPTURED_AT),
            item("브랜드", "니트 화이트", 40_000, CAPTURED_AT)
        };
        add(otherUserId, items);
        jdbc.update("update products set price_group_key = '다른 규칙의 키' where name = '니트 네이비'");
        // 채울 상품이 함께 있어 update가 나가도 나머지 행은 건드리지 않아야 한다
        jdbc.update("update products set price_group_key = null where name = '니트 블랙'");
        String otherRows =
                "select name, price_group_key, xmin::text from products"
                        + " where name <> '니트 블랙' order by name";
        List<Map<String, Object>> before = jdbc.queryForList(otherRows);

        add(userId, items);

        assertThat(jdbc.queryForList(otherRows)).isEqualTo(before);
        assertThat(priceGroupKey("니트 네이비")).isEqualTo("다른 규칙의 키");
    }

    @Test
    @DisplayName("상품명으로 찾는 조회가 인덱스를 타도록 유니크 제약은 상품명이 앞이다")
    void products_uniqueIndex_startsWithName() {
        assertThat(
                        jdbc.queryForList(
                                "select indexdef from pg_indexes where tablename = 'products'",
                                String.class))
                .anySatisfy(
                        index ->
                                assertThat(index)
                                        .contains("UNIQUE", "(name, brand)", "NULLS NOT DISTINCT"));
    }

    @Test
    @DisplayName("200개를 담아도 상품·가격 기록 저장과 가격 확인·비교, 분류 찾기는 묶어서 해, 항목 저장 말고는 SQL이 11번뿐이다")
    void add_200Items_savesProductsAndPricesInBulk() {
        WishlistAddItemRequest[] items =
                IntStream.range(0, 200)
                        .mapToObj(n -> item("브랜드", "상품 " + n, 1_000, CAPTURED_AT))
                        .toArray(WishlistAddItemRequest[]::new);

        assertThat(countStatements(() -> add(userId, items))).isEqualTo(200 + 11);

        assertThat(count("products")).isEqualTo(200);
        assertThat(count("product_prices")).isEqualTo(200);
        assertThat(count("price_records")).isEqualTo(200);
    }

    @Test
    @DisplayName("이미 있는 상품 200개는 키가 있으면 SQL이 늘지 않고, 모두 비었으면 한 번만 는다")
    void add_200ExistingItems_fillsKeysInBulk() {
        WishlistAddItemRequest[] items =
                IntStream.range(0, 200)
                        .mapToObj(n -> item("브랜드", "상품 " + n, 1_000, CAPTURED_AT))
                        .toArray(WishlistAddItemRequest[]::new);
        add(createUser(), items);

        assertThat(countStatements(() -> add(userId, items))).isEqualTo(200 + 11);

        jdbc.update("update products set price_group_key = null");
        assertThat(countStatements(() -> add(otherUserId, items))).isEqualTo(200 + 12);
        assertThat(count("products where price_group_key is null")).isZero();
    }

    @Test
    @DisplayName("500개까지 담을 수 있고, 넘으면 W002로 요청 전체를 취소한다. 이미 담긴 상품은 세지 않는다")
    void add_overLimit_cancelsWholeRequest() {
        fillWishlist(499);
        add(item("브랜드", "500번째", 1_000, CAPTURED_AT));

        assertThat(add(item("브랜드", "500번째", 1_000, CAPTURED_AT)).status())
                .isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertErrorCode(
                () ->
                        add(
                                userId,
                                item("브랜드", "500번째", 900, CAPTURED_AT.plusSeconds(1)),
                                item("브랜드", "501번째", 1_000, CAPTURED_AT)),
                ErrorCode.WISHLIST_LIMIT_EXCEEDED);

        assertThat(count("wishlist_items")).isEqualTo(500);
        assertThat(count("products where name = '501번째'")).isZero();
        assertThat(count("price_records")).isEqualTo(1);
        assertThat(count("wishlist_items where sale_price = 900")).isZero();
    }

    @Test
    @DisplayName("탈퇴한 회원의 토큰으로 담으면 A001이고 아무것도 저장하지 않는다")
    void add_withdrawnUser_isUnauthorized() {
        assertErrorCode(
                () -> add(999L, item("브랜드", "Hoodie", 50_000, CAPTURED_AT)),
                ErrorCode.UNAUTHORIZED);

        assertThat(count("products")).isZero();
    }

    @Test
    @DisplayName("고정 상품이 먼저, 그다음 최근에 담은 순이다. 늦게 보낸 옛 캡처는 뒤로 간다")
    void getItems_ordersByMustBuyThenRecent() {
        Long pinned = add(item("브랜드", "고정", 1_000, CAPTURED_AT.minusSeconds(100))).item().id();
        add(item("브랜드", "최근", 1_000, CAPTURED_AT));
        add(item("브랜드", "예전", 1_000, CAPTURED_AT.minusSeconds(50)));
        wishlistService.update(
                userId, pinned, new WishlistUpdateRequest(null, null, null, true, null));

        assertThat(items(userId))
                .extracting(WishlistItemResponse::name)
                .containsExactly("고정", "최근", "예전");
    }

    @Test
    @DisplayName("고친 이름과 가격은 본인 목록에만 보이고 공용 상품과 가격 기록은 그대로다")
    void update_nameAndPrice_affectsOnlyOwnItem() {
        Long itemId = add(item("브랜드", "Hoodie", 50_000, 45_000, CAPTURED_AT)).item().id();
        add(otherUserId, item("브랜드", "Hoodie", 50_000, 45_000, CAPTURED_AT));

        WishlistItemResponse updated =
                wishlistService.update(
                        userId,
                        itemId,
                        new WishlistUpdateRequest("  내   후드 ", 30_000, null, null, null));

        assertThat(updated.name()).isEqualTo("내 후드");
        assertThat(updated.salePrice()).isEqualTo(30_000);
        assertThat(updated.couponPrice()).isNull();
        assertThat(items(userId)).containsExactly(updated);
        assertThat(items(otherUserId))
                .extracting(WishlistItemResponse::name, WishlistItemResponse::salePrice)
                .containsExactly(tuple("Hoodie", 50_000));
        assertThat(jdbc.queryForList("select name from products", String.class))
                .containsExactly("Hoodie");
        assertThat(jdbc.queryForList("select sale_price from price_records", Integer.class))
                .containsExactly(50_000);
    }

    @Test
    @DisplayName("보낸 값만 바꾸고, 같은 판매가를 다시 보내면 쿠폰가를 지우지 않으며, 빈 메모는 지운다")
    void update_partial_changesOnlySentFields() {
        Long itemId = add(item("브랜드", "Hoodie", 50_000, 45_000, CAPTURED_AT)).item().id();
        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest(null, 50_000, "네이비", null, null));
        assertThat(items(userId).getFirst().optionText()).isEqualTo("네이비");
        assertThat(items(userId).getFirst().couponPrice()).isEqualTo(45_000);

        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest(null, null, "", null, null));

        assertThat(items(userId))
                .containsExactly(
                        new WishlistItemResponse(
                                itemId,
                                "브랜드",
                                "Hoodie",
                                ProductCategory.TOP,
                                null,
                                50_000,
                                45_000,
                                0,
                                45_000,
                                null,
                                false,
                                CAPTURED_AT,
                                INSUFFICIENT,
                                null,
                                null,
                                null));
    }

    @Test
    @DisplayName("고친 가격은 그 전에 찍은 캡처로 되돌아가지 않고, 그 뒤 캡처로는 바뀐다")
    void update_price_isNotOverwrittenByOlderCapture() {
        Long itemId = add(item("브랜드", "Hoodie", 50_000, CAPTURED_AT)).item().id();
        Instant editedAt = clock.instant();
        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest(null, 30_000, null, null, null));
        clock.advance(Duration.ofMinutes(1));

        assertThat(add(item("브랜드", "Hoodie", 48_000, editedAt.minusSeconds(1))).item().salePrice())
                .isEqualTo(30_000);
        assertThat(add(item("브랜드", "Hoodie", 48_000, editedAt.plusSeconds(1))).item().salePrice())
                .isEqualTo(48_000);
    }

    @Test
    @DisplayName("없는 상품과 남의 상품을 고치면 똑같이 W001이고 바뀌지 않는다")
    void update_notOwned_isNotFound() {
        Long othersItemId =
                add(otherUserId, item("브랜드", "Hoodie", 50_000, CAPTURED_AT)).getFirst().item().id();
        WishlistUpdateRequest request = new WishlistUpdateRequest("바꿈", null, null, null, null);

        assertErrorCode(
                () -> wishlistService.update(userId, othersItemId, request),
                ErrorCode.WISHLIST_ITEM_NOT_FOUND);
        assertErrorCode(
                () -> wishlistService.update(userId, 999L, request),
                ErrorCode.WISHLIST_ITEM_NOT_FOUND);
        assertThat(items(otherUserId).getFirst().name()).isEqualTo("Hoodie");
    }

    @Test
    @DisplayName("여러 개를 지우며 없는 것과 남의 것은 조용히 건너뛰고, 가격 기록은 남는다")
    void delete_mixedIds_deletesOnlyOwn() {
        List<WishlistAddResult> mine =
                add(
                        userId,
                        item("브랜드", "A", 1_000, CAPTURED_AT),
                        item("브랜드", "B", 1_000, CAPTURED_AT),
                        item("브랜드", "C", 1_000, CAPTURED_AT));
        Long othersItemId =
                add(otherUserId, item("브랜드", "A", 1_000, CAPTURED_AT)).getFirst().item().id();

        wishlistService.delete(
                userId,
                List.of(mine.get(0).item().id(), mine.get(1).item().id(), othersItemId, 999L));

        assertThat(items(userId)).extracting(WishlistItemResponse::name).containsExactly("C");
        assertThat(items(otherUserId)).hasSize(1);
        assertThat(count("price_records")).isEqualTo(3);
    }

    @Test
    @DisplayName("한 번에 500개까지 지울 수 있고, 넘으면 C001이고 하나도 지우지 않는다")
    void delete_moreThan500_isInvalid() {
        Long itemId = add(item("브랜드", "Hoodie", 1_000, CAPTURED_AT)).item().id();

        assertErrorCode(
                () -> wishlistService.delete(userId, Collections.nCopies(501, itemId)),
                ErrorCode.INVALID_INPUT_VALUE);
        assertThat(items(userId)).hasSize(1);

        wishlistService.delete(userId, Collections.nCopies(500, itemId));
        assertThat(items(userId)).isEmpty();
    }

    @Test
    @DisplayName("지울 번호가 비어 있으면 아무 일도 하지 않는다")
    void delete_emptyIds_doesNothing() {
        add(item("브랜드", "Hoodie", 1_000, CAPTURED_AT));

        wishlistService.delete(userId, List.of());

        assertThat(items(userId)).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({
        ", 60000, , 0, 60000",
        "1, 60000, , 0, 60000",
        "3, 60000, , 300, 59700",
        "9, 60000, , 2400, 57600",
        ", 60000, 50000, 0, 50000",
        "1, 60000, 50000, 0, 50000",
        "3, 60000, 50000, 250, 49750",
        "9, 60000, 50000, 2000, 48000",
        ", 60000, 70000, 0, 60000",
        "1, 60000, 70000, 0, 60000",
        "3, 60000, 70000, 300, 59700",
        "9, 60000, 70000, 2400, 57600",
        "3, 199, , 0, 199"
    })
    @DisplayName("등급 할인액과 예상가는 쿠폰가와 판매가 중 작은 값에서 등급 할인율로 계산하고 1원 미만은 버린다")
    void getItems_expectedPrice_followsGradeAndCouponPrice(
            Integer grade,
            int salePrice,
            Integer couponPrice,
            int gradeDiscountAmount,
            int expectedPrice) {
        add(item("브랜드", "Hoodie", salePrice, CAPTURED_AT));
        // 판매가보다 비싼 쿠폰가는 담을 수 없으므로 직접 넣는다
        jdbc.update("update wishlist_items set coupon_price = ?", couponPrice);
        changeGrade(grade);

        assertExpectedPrice(items(userId).getFirst(), gradeDiscountAmount, expectedPrice);
    }

    @Test
    @DisplayName("등급을 바꾼 뒤 목록을 다시 읽으면 예상가가 바뀐다")
    void getItems_gradeChanged_recalculates() {
        add(item("브랜드", "Hoodie", 60_000, CAPTURED_AT));
        changeGrade(9);
        assertExpectedPrice(items(userId).getFirst(), 2_400, 57_600);

        changeGrade(3);

        assertExpectedPrice(items(userId).getFirst(), 300, 59_700);
    }

    @Test
    @DisplayName("담기 응답의 예상가는 목록 조회와 같다")
    void add_expectedPrice_matchesList() {
        changeGrade(9);

        WishlistItemResponse added = add(item("브랜드", "Hoodie", 60_000, 50_000, CAPTURED_AT)).item();

        assertExpectedPrice(added, 2_000, 48_000);
        assertThat(items(userId)).containsExactly(added);
    }

    @Test
    @DisplayName("한 요청에 같은 상품이 또 있으면 예상가는 각 결과의 판매가와 쿠폰가로 계산한다")
    void add_sameProductTwice_usesPriceOfEachResult() {
        changeGrade(9);

        List<WishlistAddResult> results =
                add(
                        userId,
                        item("브랜드", "Hoodie", 60_000, 50_000, CAPTURED_AT),
                        item("브랜드", "Hoodie", 40_000, CAPTURED_AT.plusSeconds(1)));

        assertExpectedPrice(results.get(0).item(), 2_000, 48_000);
        assertExpectedPrice(results.get(1).item(), 1_600, 38_400);
    }

    @Test
    @DisplayName("판매가를 고치면 쿠폰가 없이 새 판매가로 예상가를 계산하고 목록 조회와 같다")
    void update_salePrice_recalculatesExpectedPrice() {
        changeGrade(9);
        Long itemId = add(item("브랜드", "Hoodie", 60_000, 50_000, CAPTURED_AT)).item().id();

        WishlistItemResponse updated =
                wishlistService.update(
                        userId, itemId, new WishlistUpdateRequest(null, 55_000, null, null, null));

        assertExpectedPrice(updated, 2_200, 52_800);
        assertThat(items(userId)).containsExactly(updated);
    }

    @Test
    @DisplayName("가격 확인 응답의 예상가는 목록 조회와 같다")
    void confirmPrice_expectedPrice_matchesList() {
        changeGrade(9);
        Long itemId = add(item("브랜드", "Hoodie", 60_000, 50_000, CAPTURED_AT)).item().id();

        WishlistItemResponse confirmed = wishlistService.confirmPrice(userId, itemId, 60_000);

        assertExpectedPrice(confirmed, 2_000, 48_000);
        assertThat(items(userId)).containsExactly(confirmed);
    }

    @Test
    @DisplayName("탈퇴한 회원의 목록은 오류 없이 비어 있다")
    void getItems_withdrawnUser_isEmpty() {
        assertThat(items(999L)).isEmpty();
    }

    private void changeGrade(Integer grade) {
        jdbc.update("update users set musinsa_grade = ? where id = ?", grade, userId);
    }

    private static void assertExpectedPrice(
            WishlistItemResponse item, int gradeDiscountAmount, int expectedPrice) {
        assertThat(item)
                .extracting(
                        WishlistItemResponse::gradeDiscountAmount,
                        WishlistItemResponse::expectedPrice)
                .containsExactly(gradeDiscountAmount, expectedPrice);
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private void fillWishlist(int size) {
        jdbc.update(
                "insert into products (name, created_at, updated_at)"
                        + " select 'filler ' || n, now(), now()"
                        + " from generate_series(1, ?) n",
                size);
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " select ?, id, 'ETC', 1000, now(), now(), false, now(), now() from products",
                userId);
    }

    private WishlistAddResult add(WishlistAddItemRequest item) {
        return add(userId, item).getFirst();
    }

    private List<WishlistAddResult> add(Long owner, WishlistAddItemRequest... items) {
        return wishlistService.add(owner, new WishlistAddRequest(Arrays.asList(items))).results();
    }

    private List<WishlistItemResponse> items(Long owner) {
        return wishlistService.getItems(owner).items();
    }

    private String priceGroupKey(String productName) {
        return jdbc.queryForObject(
                "select price_group_key from products where name = ?", String.class, productName);
    }

    private static WishlistAddItemRequest item(
            String brand, String name, int salePrice, Instant capturedAt) {
        return item(brand, name, salePrice, null, capturedAt);
    }

    private static WishlistAddItemRequest item(
            String brand, String name, int salePrice, Integer couponPrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                brand, name, null, null, salePrice, couponPrice, capturedAt, null, false);
    }

    private static WishlistAddItemRequest categorized(
            ProductCategory category, String subCategory, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", "Hoodie", category, subCategory, 50_000, null, capturedAt, false, false);
    }

    private static void assertCategory(
            WishlistItemResponse item, ProductCategory category, String subCategory) {
        assertThat(item.category()).isEqualTo(category);
        assertThat(item.subCategory()).isEqualTo(subCategory);
    }

    private static void assertErrorCode(Runnable request, ErrorCode expected) {
        assertThatThrownBy(request::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private long countStatements(Runnable request) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            request.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    @ComponentScan(
            basePackageClasses = {
                WishlistService.class,
                ProductService.class,
                CartCouponService.class,
                OwnedCouponService.class
            })
    static class Services {}
}
