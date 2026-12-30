package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.domain.PriceReliability;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 이름이 "..."으로 잘린 캡처를 담는 규칙을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistTruncatedNameTest {

    private static final Instant NOW = Instant.parse("2026-12-23T03:00:00Z");
    private static final Instant T1 = Instant.parse("2026-12-20T05:00:00Z");
    private static final Instant T2 = T1.plus(1, ChronoUnit.DAYS);
    private static final Instant T3 = T1.plus(2, ChronoUnit.DAYS);

    @Autowired private WishlistService wishlistService;
    @Autowired private WishlistPriceRecordService priceRecordService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        userId = createUser();
        otherUserId = createUser();
    }

    // ── 공용 상품과의 연결 ──

    @Test
    @DisplayName("앞부분이 맞는 상품이 하나뿐이면 그 상품으로 담아 전체 이름과 색이 보인다")
    void add_onlyOneMatch_linksToProduct() {
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1), item("레더 자켓 블랙", 60_000, T2));

        WishlistAddResult result = add(item("레더 자...", 40_000, T3));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(result.item().name()).isEqualTo("레더 자켓 블랙");
        assertThat(result.item().colorName()).isEqualTo("블랙");
        assertThat(result.item().priceComparison().lowestPrice()).isEqualTo(50_000);
        assertThat(items(userId)).containsExactly(result.item());
        assertThat(productNames()).containsExactly("레더 자켓 블랙");
        assertThat(truncatedNames()).containsExactly("레더 자...");
    }

    @Test
    @DisplayName("색만 다른 상품이 여럿이면 잘린 이름으로 담고, 그 상품들의 가격 기록과 비교한다")
    void add_matchesDifferOnlyInColor_borrowsPriceGroup() {
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1), item("레더 자켓 화이트", 60_000, T1));

        WishlistAddResult result = add(item("레더 자...", 40_000, T2));

        assertThat(result.item().name()).isEqualTo("레더 자...");
        assertThat(result.item().colorName()).isNull();
        assertThat(result.item().priceComparison().lowestPrice()).isEqualTo(50_000);
        assertThat(priceGroupKey("레더 자...")).isNotNull().isEqualTo(priceGroupKey("레더 자켓 블랙"));
        assertThat(priceRecordService.getPriceRecords(userId, result.item().id()).records())
                .hasSize(2);
    }

    @Test
    @DisplayName("맞는 상품이 여럿이고 색 말고도 다르면 비교할 기록이 부족하다")
    void add_matchesAreDifferentProducts_isInsufficient() {
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1), item("레더 자수 셔츠", 60_000, T1));

        WishlistAddResult result = add(item("레더 자...", 40_000, T2));

        assertThat(result.item().name()).isEqualTo("레더 자...");
        assertThat(result.item().priceComparison().reliability())
                .isEqualTo(PriceReliability.INSUFFICIENT);
        assertThat(priceGroupKey("레더 자...")).isNull();
    }

    @Test
    @DisplayName("맞는 상품 중 묶음 키가 빈 상품이 있으면 키를 빌리지 않는다")
    void add_matchWithoutKey_doesNotBorrow() {
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1), item("레더 자켓 화이트", 60_000, T1));
        jdbc.update("update products set price_group_key = null where name = '레더 자켓 화이트'");

        add(item("레더 자...", 40_000, T2));

        assertThat(priceGroupKey("레더 자...")).isNull();
    }

    @Test
    @DisplayName("빌린 묶음 키는 다시 캡처할 때 다시 정하고, 조회할 때는 그대로 둔다")
    void add_again_redecidesPriceGroup() {
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1), item("레더 자켓 화이트", 60_000, T1));
        add(item("레더 자...", 40_000, T1));
        add(otherUserId, item("레더 자수 셔츠", 60_000, T1));

        assertThat(items(userId).getFirst().priceComparison().lowestPrice()).isEqualTo(50_000);
        assertThat(priceGroupKey("레더 자...")).isNotNull();

        WishlistAddResult again = add(item("레더 자...", 40_000, T2));

        assertThat(again.item().priceComparison().reliability())
                .isEqualTo(PriceReliability.INSUFFICIENT);
        assertThat(priceGroupKey("레더 자...")).isNull();
    }

    @Test
    @DisplayName("브랜드가 다르거나 없는 상품과는 잇지 않는다")
    void add_brandDiffersOrUnknown_doesNotLink() {
        add(otherUserId, item("다른 브랜드", "레더 자켓 블랙", 50_000, T1));
        add(otherUserId, item(null, "레더 자켓 블랙", 50_000, T1));

        assertThat(add(item("브랜드", "레더 자...", 40_000, T1)).item().name()).isEqualTo("레더 자...");
        assertThat(add(item(null, "레더 자...", 40_000, T1)).item().name()).isEqualTo("레더 자...");
    }

    @ParameterizedTest
    @CsvSource({"100%..., 100점 니트", "A_B..., AxB 니트", "A\\..., A% 니트", "레더 자..., 블랙 레더 자켓"})
    @DisplayName("앞부분의 특수문자는 글자 그대로 비교하고, 이름의 처음부터 맞아야 한다")
    void add_wildcardInPrefix_isLiteral(String truncatedName, String fullName) {
        add(otherUserId, item(fullName, 50_000, T1));

        assertThat(add(item(truncatedName, 40_000, T1)).item().name()).isEqualTo(truncatedName);
    }

    @Test
    @DisplayName("특수문자까지 앞부분과 같은 상품은 잇는다")
    void add_wildcardInBothNames_links() {
        add(otherUserId, item("100%_\\ 니트", 50_000, T1));

        assertThat(add(item("100%_\\...", 40_000, T1)).item().name()).isEqualTo("100%_\\ 니트");
    }

    @ParameterizedTest
    @CsvSource({"레더 자켓 블...", "레더 자켓 블…", "레더 자켓 블⋯", "레더 자켓 블….", "레더 자켓 블.."})
    @DisplayName("다른 잘린 이름은 표기가 어떻든 맞는 상품으로 세지 않는다")
    void add_otherTruncatedNames_areNotMatches(String truncatedRow) {
        insertProduct(truncatedRow);
        assertThat(add(item("레더 자...", 40_000, T1)).item().name()).isEqualTo("레더 자...");

        insertProduct("레더 자켓 블랙.");

        assertThat(add(otherUserId, item("레더 자...", 40_000, T1)).getFirst().item().name())
                .isEqualTo("레더 자켓 블랙.");
    }

    @Test
    @DisplayName("끝의 말줄임 표기가 달라도 같은 이름으로 저장한다")
    void add_ellipsisDiffers_isSameName() {
        Long itemId = add(item("레더 자 …", 40_000, T1)).item().id();

        for (String name : List.of("레더 자⋯", "레더 자..", "레더 자.....", "레더 자…")) {
            WishlistAddResult again = add(item(name, 40_000, T2));
            assertThat(again.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
            assertThat(again.item().id()).isEqualTo(itemId);
        }
        assertThat(productNames()).containsExactly("레더 자...");
    }

    // ── 전체 이름 캡처 ──

    @Test
    @DisplayName("잘린 이름으로 담은 뒤 전체 이름을 찍으면 그 상품으로 이어지고 가격을 반영한다")
    void add_fullNameAfterTruncated_linksItem() {
        Long itemId = add(item("레더 자...", 50_000, T1)).item().id();
        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest(null, null, "네이비", true, null));

        WishlistAddResult result = add(item("레더 자켓 블랙", 45_000, T2));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isEqualTo(50_000);
        assertThat(result.item().id()).isEqualTo(itemId);
        assertThat(result.item().name()).isEqualTo("레더 자켓 블랙");
        assertThat(result.item().optionText()).isEqualTo("네이비");
        assertThat(result.item().isMustBuy()).isTrue();
        assertThat(result.item().addedAt()).isEqualTo(T1);
        assertThat(items(userId)).containsExactly(result.item());
        assertThat(records()).containsExactly("레더 자켓 블랙 45000 USER_CAPTURE");
    }

    @Test
    @DisplayName("이어진 상품은 전체 이름으로도 잘린 이름으로도 다시 알아본다")
    void add_afterLinked_recognizesBothNames() {
        Long itemId = add(item("레더 자...", 50_000, T1)).item().id();
        add(item("레더 자켓 블랙", 50_000, T2));

        assertThat(add(item("레더 자켓 블랙", 48_000, T3)).item().id()).isEqualTo(itemId);
        assertThat(add(item("레더 자...", 47_000, NOW)).item().id()).isEqualTo(itemId);
        assertThat(prices()).containsExactly(47_000);
    }

    @Test
    @DisplayName("맞는 잘린 상품이 여럿이면 잇지 않고 새로 담는다")
    void add_fullNameWithSeveralTruncated_addsNew() {
        add(userId, item("레더 자...", 50_000, T1), item("레더 자...", 60_000, T1));

        WishlistAddResult result = add(item("레더 자켓 블랙", 50_000, T2));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(items(userId))
                .extracting(WishlistItemResponse::name)
                .containsExactlyInAnyOrder("레더 자...", "레더 자...", "레더 자켓 블랙");
    }

    @Test
    @DisplayName("이미 이어진 상품에는 다른 전체 이름을 잇지 않는다")
    void add_otherFullNameAfterLinked_addsNew() {
        add(item("레더 자...", 50_000, T1));
        add(item("레더 자켓 블랙", 50_000, T2));

        assertThat(add(item("레더 자켓 화이트", 50_000, T3)).status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(items(userId)).hasSize(2);
    }

    @Test
    @DisplayName("브랜드가 다르거나 없는 잘린 상품에는 전체 이름을 잇지 않는다")
    void add_fullNameWithOtherBrand_addsNew() {
        add(userId, item("다른 브랜드", "레더 자...", 50_000, T1), item(null, "레더 자...", 50_000, T1));

        assertThat(add(item("레더 자켓 블랙", 50_000, T2)).status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(add(item(null, "레더 자켓 블랙", 50_000, T2)).status())
                .isEqualTo(WishlistAddStatus.ADDED);
    }

    @Test
    @DisplayName("전체 이름 캡처가 더 먼저 찍은 것이면 이름만 잇고 가격은 그대로 둔다")
    void add_olderFullName_linksWithoutPrice() {
        add(item("레더 자...", 50_000, T2));

        WishlistAddResult result = add(item("레더 자켓 블랙", 60_000, T1));

        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().name()).isEqualTo("레더 자켓 블랙");
        assertThat(result.item().salePrice()).isEqualTo(50_000);
    }

    // ── 잘린 이름 캡처 ──

    @Test
    @DisplayName("한 화면의 똑같은 잘린 이름 둘은 맞는 상품이 하나여도 잇지 않고 각각 담는다")
    void add_twoSameNamesOnOneScreen_addsBoth() {
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1));

        List<WishlistAddResult> results =
                add(userId, item("레더 자...", 50_000, T2), item("레더 자...", 50_000, T2));

        assertThat(results)
                .extracting(WishlistAddResult::status)
                .containsOnly(WishlistAddStatus.ADDED);
        assertThat(items(userId))
                .extracting(WishlistItemResponse::name)
                .containsExactly("레더 자...", "레더 자...");
    }

    @Test
    @DisplayName("겹쳐 찍은 화면 두 장의 같은 상품은 하나로 담고 결과는 요청 순서다")
    void add_overlappingScreens_addsOnce() {
        List<WishlistAddResult> results =
                add(
                        userId,
                        item("레더 자...", 60_000, T2),
                        item("레더 자...", 50_000, T1),
                        item("레더 자...", 60_000, T1),
                        item("레더 자...", 70_000, T2));

        assertThat(results)
                .extracting(result -> result.status() + " " + result.item().salePrice())
                .containsExactly(
                        "ALREADY_IN 60000", "ADDED 50000", "ADDED 60000", "ALREADY_IN 70000");
        assertThat(prices()).containsExactlyInAnyOrder(70_000, 60_000);
    }

    @Test
    @DisplayName("이어서 찍은 화면에서 가격이 다르면 가격이 바뀐 것이 아니라 다른 상품이다")
    void add_scrolledScreens_keepsAllItems() {
        Instant next = T1.plusSeconds(600);
        WishlistAddItemRequest[] scrolled = {
            item("레더 자...", 50_000, T1),
            item("레더 자...", 60_000, T1),
            item("레더 자...", 60_000, next),
            item("레더 자...", 70_000, next)
        };

        add(userId, scrolled);
        add(userId, scrolled);

        assertThat(prices()).containsExactlyInAnyOrder(50_000, 60_000, 70_000);
    }

    @Test
    @DisplayName("이어서 찍은 화면을 따로 담거나 나중 화면을 먼저 담아도 모두 남는다")
    void add_scrolledScreensSeparately_keepsAllItems() {
        add(userId, screen("60000 70000", T1.plusSeconds(60)));
        add(userId, screen("50000 60000", T1));
        add(userId, screen("40000 45000", T1.plusSeconds(120)));

        assertThat(prices()).containsExactlyInAnyOrder(40_000, 45_000, 50_000, 60_000, 70_000);
    }

    @Test
    @DisplayName("10분이 지나 찍은 화면에서 가격이 다르면 가격이 바뀐 것이다")
    void add_screenAfterTenMinutes_changesPrice() {
        add(item("레더 자...", 50_000, T1));

        WishlistAddResult result = add(item("레더 자...", 55_000, T1.plusSeconds(601)));

        assertThat(result.previousSalePrice()).isEqualTo(50_000);
        assertThat(prices()).containsExactly(55_000);
    }

    @Test
    @DisplayName("맞는 상품이 하나여도 이어서 찍은 다른 가격의 상품은 잇지 않고 따로 담는다")
    void add_scrolledScreensWithOneMatch_addsSecondUnlinked() {
        insertProduct("레더 자켓 블랙");

        List<WishlistAddResult> results =
                add(
                        userId,
                        item("레더 자...", 50_000, T1),
                        item("레더 자...", 70_000, T1.plusSeconds(60)));

        assertThat(results)
                .extracting(result -> result.status() + " " + result.item().name())
                .containsExactly("ADDED 레더 자켓 블랙", "ADDED 레더 자...");
    }

    @Test
    @DisplayName("한 화면에서 앞부분이 겹치는 다른 잘린 이름은 모두 담는다")
    void add_overlappingPrefixesOnOneScreen_addsBoth() {
        insertProduct("레더 자켓 블랙");

        add(userId, item("레더...", 50_000, T1), item("레더 자...", 60_000, T1));
        add(userId, item("레더 자켓 블랙", 80_000, T1), item("레더 자켓...", 90_000, T1));

        assertThat(prices()).contains(60_000, 90_000);
    }

    @Test
    @DisplayName("이름이 잘린 상품의 가격은 예전에 담아 확인을 기다리던 것이어도 기록하지 않는다")
    void confirmPrice_truncatedNameAddedBefore_isNotRecorded() {
        Long itemId = add(item("레더 자...", 50_000, T1)).item().id();
        jdbc.update(
                "update wishlist_items set truncated_name = null, is_price_check_needed = true,"
                        + " is_recordable_on_confirm = true where id = ?",
                itemId);

        wishlistService.confirmPrice(userId, itemId, 50_000);

        assertThat(records()).isEmpty();
    }

    @Test
    @DisplayName("더 짧게 잘린 이름의 상품이 이번 요청에서 전체 이름으로 이어져도 다른 상품을 따로 담는다")
    void add_similarNameLinkedByFullName_addsOther() {
        add(item("레더 자켓...", 50_000, T2));

        add(userId, item("레더 자켓 블랙", 50_000, T1), item("레더 자...", 60_000, T2));

        assertThat(prices()).containsExactlyInAnyOrder(50_000, 60_000);
    }

    @Test
    @DisplayName("더 짧게 잘린 이름의 상품이 이번 요청에서 맞는 상품으로 이어져도 다른 상품을 따로 담는다")
    void add_similarNameLinkedByMatch_addsOther() {
        add(item("레더 자켓...", 50_000, T2));
        insertProduct("레더 자켓 블랙");

        add(userId, item("레더 자켓...", 50_000, T1), item("레더 자...", 60_000, T2));

        assertThat(prices()).containsExactlyInAnyOrder(50_000, 60_000);
    }

    @Test
    @DisplayName("먼저 찍은 화면이 어느 상품인지 몰라도, 이어서 찍은 화면을 보고 알 수 있으면 정한다")
    void add_unknownScreen_isDecidedAfterOthers() {
        add(userId, screen("50000 60000", T1));
        WishlistAddItemRequest[] scrolled = {
            item("레더 자...", 55_000, T2),
            item("레더 자...", 50_000, T2.plusSeconds(60)),
            item("레더 자...", 60_000, T2.plusSeconds(60))
        };

        add(userId, scrolled);
        assertThat(prices()).containsExactlyInAnyOrder(50_000, 55_000, 60_000);

        add(userId, scrolled);
        assertThat(prices()).containsExactlyInAnyOrder(50_000, 55_000, 60_000);
    }

    @Test
    @DisplayName("이어서 찍은 화면으로 남은 상품이 하나가 되면 그 가격이 바뀐 것이고, 다시 보내도 같다")
    void add_unknownScreen_changesRemainingOne() {
        add(userId, screen("50000 60000", T1));
        WishlistAddItemRequest[] scrolled = {
            item("레더 자...", 55_000, T2), item("레더 자...", 50_000, T2.plusSeconds(60))
        };

        add(userId, scrolled);
        assertThat(prices()).containsExactlyInAnyOrder(50_000, 55_000);

        add(userId, scrolled);
        assertThat(prices()).containsExactlyInAnyOrder(50_000, 55_000);
    }

    @Test
    @DisplayName("모르는 화면이 여럿이고 가격이 같은 상품이 섞여 있어도 다시 보내면 그대로다")
    void add_severalUnknownScreens_isRepeatable() {
        add(userId, screen("50000 60000 70000", T1));
        WishlistAddItemRequest[] scrolled = {
            item("레더 자...", 50_000, T2),
            item("레더 자...", 55_000, T2),
            item("레더 자...", 60_000, T2.plusSeconds(60)),
            item("레더 자...", 56_000, T2.plusSeconds(60))
        };

        add(userId, scrolled);
        List<String> saved = namesAndPrices(userId);
        add(userId, scrolled);

        assertThat(namesAndPrices(userId)).isEqualTo(saved);
    }

    @Test
    @DisplayName("이어서 찍은 전체 이름의 가격이 잘린 상품과 다르면 잇지 않고 새로 담는다")
    void add_fullNameJustAfterWithOtherPrice_addsNew() {
        add(item("레더 자...", 50_000, T1));

        WishlistAddResult result = add(item("레더 자켓 블랙", 60_000, T1.plusSeconds(60)));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(prices()).containsExactlyInAnyOrder(50_000, 60_000);
    }

    @Test
    @DisplayName("화면을 어떻게 섞어 보내도 실패하지 않고, 다시 보내면 목록이 그대로다")
    void add_randomScreens_isRepeatable() {
        Random random = new Random(11);
        String[] names = {
            "레더 자...", "레더 자...", "레더 자...", "레더...", "레더 자켓...", "레더 자켓 블랙", "레더 자켓 화이트"
        };
        for (int round = 0; round < 100; round++) {
            Long owner = createUser();
            for (int request = 0; request < 3; request++) {
                Instant start = T1.plus(random.nextInt(3), ChronoUnit.HOURS);
                WishlistAddItemRequest[] items =
                        IntStream.range(0, 1 + random.nextInt(8))
                                .mapToObj(
                                        n ->
                                                item(
                                                        names[random.nextInt(names.length)],
                                                        10_000 * (1 + random.nextInt(7)),
                                                        start.plusSeconds(
                                                                300L * random.nextInt(5))))
                                .toArray(WishlistAddItemRequest[]::new);

                add(owner, items);
                List<String> saved = namesAndPrices(owner);
                add(owner, items);

                assertThat(namesAndPrices(owner)).as(Arrays.toString(items)).isEqualTo(saved);
            }
        }
    }

    @Test
    @DisplayName("찍은 날짜를 모르는 화면은 지금 찍은 것으로 보아 나중에 처리한다")
    void add_unknownDateScreen_isProcessedLast() {
        List<WishlistAddResult> results =
                add(userId, item("레더 자...", 45_000, null), item("레더 자...", 50_000, T1));

        assertThat(results)
                .extracting(WishlistAddResult::status)
                .containsExactly(WishlistAddStatus.ALREADY_IN, WishlistAddStatus.ADDED);
        assertThat(results.getFirst().previousSalePrice()).isEqualTo(50_000);
        assertThat(prices()).containsExactly(45_000);
    }

    @ParameterizedTest
    @CsvSource({
        "50000 60000, 50000 55000, 50000 55000",
        "50000 60000, 45000 55000, 50000 60000",
        "50000 60000, 55000, 50000 60000",
        "50000 60000, 45000 45000, 45000 45000",
        "50000 60000, 45000 45000 45000, 45000 45000 45000",
        "50000, 45000 55000, 45000 50000 55000",
        "50000, 45000, 45000",
        "50000 60000, 60000, 50000 60000"
    })
    @DisplayName("다시 찍은 화면은 가격으로 짝짓고, 같은 요청을 다시 보내도 늘거나 바뀌지 않는다")
    void add_recapturedScreen_pairsByPrice(String saved, String captured, String expected) {
        add(userId, screen(saved, T1));

        WishlistAddItemRequest[] recaptured = screen(captured, T2);
        add(userId, recaptured);
        assertThat(prices()).containsExactlyInAnyOrder(numbers(expected));
        List<WishlistItemResponse> before = items(userId);

        List<WishlistAddResult> again = add(userId, recaptured);

        assertThat(again)
                .extracting(WishlistAddResult::status)
                .containsOnly(WishlistAddStatus.ALREADY_IN);
        assertThat(again).extracting(WishlistAddResult::previousSalePrice).containsOnlyNulls();
        assertThat(items(userId)).isEqualTo(before);
    }

    @Test
    @DisplayName("어느 상품인지 모르면 가격을 그대로 두고 ALREADY_IN이며, 이전 가격과 가격 확인은 비운다")
    void add_unknownItem_keepsPrices() {
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1), item("레더 자켓 화이트", 60_000, T1));
        add(userId, screen("50000 60000", T1));

        WishlistAddResult result = add(item("레더 자...", 10_000, T2));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.priceCheck()).isNull();
        assertThat(result.item().salePrice()).isIn(50_000, 60_000);
        assertThat(result.item().priceCheck()).isNull();
    }

    @Test
    @DisplayName("여러 화면을 담은 요청을 다시 보내도 상품이 늘거나 가격이 바뀌지 않는다")
    void add_sameScreensTwice_changesNothing() {
        WishlistAddItemRequest[] screens = {
            item("레더 자...", 50_000, T1),
            item("레더 자...", 60_000, T1),
            item("레더 자켓 블랙", 70_000, T1),
            item("레더 자...", 55_000, T2),
            item("레더 자...", 60_000, T2),
            item("니트 크...", 30_000, T2),
            item("레더 자...", 45_000, T3)
        };
        add(userId, screens);
        List<WishlistItemResponse> before = items(userId);
        List<String> recordsBefore = records();

        add(userId, screens);

        assertThat(items(userId)).isEqualTo(before);
        assertThat(records()).isEqualTo(recordsBefore);
    }

    @Test
    @DisplayName("늦게 온 옛 화면은 가격을 덮지 않는다")
    void add_olderScreen_keepsPrice() {
        add(item("레더 자...", 50_000, T2));

        WishlistAddResult result = add(item("레더 자...", 60_000, T1));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isNull();
        assertThat(prices()).containsExactly(50_000);
    }

    @Test
    @DisplayName("판매가가 같고 쿠폰가를 새로 읽었으면 쿠폰가를 바꾼다")
    void add_sameSalePriceWithNewCouponPrice_changesCouponPrice() {
        add(item("브랜드", "레더 자...", 50_000, 45_000, T1));

        WishlistAddResult result = add(item("브랜드", "레더 자...", 50_000, 40_000, T2));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().couponPrice()).isEqualTo(40_000);
    }

    @Test
    @DisplayName("판매가가 같고 쿠폰가를 읽지 못했으면 쿠폰가는 두고 시각만 새로 한다")
    void add_sameSalePriceWithoutCouponPrice_refreshesTimeOnly() {
        add(item("브랜드", "레더 자...", 50_000, 45_000, T1));

        WishlistAddResult result = add(item("브랜드", "레더 자...", 50_000, null, T3));

        assertThat(result.item().couponPrice()).isEqualTo(45_000);
        assertThat(add(item("레더 자...", 40_000, T2)).item().salePrice()).isEqualTo(50_000);
    }

    @Test
    @DisplayName("전체 이름으로 담은 상품을 잘린 이름으로 다시 찍어도 같은 상품이다")
    void add_truncatedAfterFullName_isSameItem() {
        Long itemId = add(item("레더 자켓 블랙", 50_000, T1)).item().id();

        WishlistAddResult result = add(item("레더 자...", 45_000, T2));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isEqualTo(50_000);
        assertThat(result.item().id()).isEqualTo(itemId);
        assertThat(result.item().name()).isEqualTo("레더 자켓 블랙");
        assertThat(productNames()).containsExactly("레더 자켓 블랙");
    }

    @Test
    @DisplayName("한 요청에서는 전체 이름을 먼저 처리해, 앞에 온 잘린 이름도 같은 상품으로 본다")
    void add_bothNamesInOneRequest_isOneItem() {
        List<WishlistAddResult> results =
                add(userId, item("레더 자...", 50_000, T2), item("레더 자켓 블랙", 50_000, T1));

        assertThat(results)
                .extracting(WishlistAddResult::status)
                .containsExactly(WishlistAddStatus.ALREADY_IN, WishlistAddStatus.ADDED);
        assertThat(items(userId)).hasSize(1);
        assertThat(productNames()).containsExactly("레더 자켓 블랙");
    }

    @Test
    @DisplayName("하나 담긴 잘린 상품을 다시 찍을 때 맞는 상품이 하나 생겼으면 잇는다")
    void add_matchFoundLater_links() {
        Long itemId = add(item("레더 자...", 50_000, T1)).item().id();
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1));
        assertThat(items(userId).getFirst().name()).isEqualTo("레더 자...");

        WishlistAddResult result = add(item("레더 자...", 50_000, T2));

        assertThat(result.item().id()).isEqualTo(itemId);
        assertThat(result.item().name()).isEqualTo("레더 자켓 블랙");
        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
    }

    @Test
    @DisplayName("담긴 상품이나 찍은 상품이 둘 이상이면 맞는 상품이 하나 생겨도 잇지 않는다")
    void add_matchFoundLaterForSeveral_doesNotLink() {
        add(item("레더 자...", 50_000, T1));
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1));

        add(userId, screen("50000 60000", T2));
        add(item("레더 자...", 50_000, T3));

        assertThat(items(userId))
                .extracting(WishlistItemResponse::name)
                .containsExactly("레더 자...", "레더 자...");
    }

    @Test
    @DisplayName("다른 회원의 상품과는 짝짓지 않는다")
    void add_otherUsersItems_areNotPaired() {
        add(otherUserId, screen("50000 60000", T1));
        List<WishlistItemResponse> others = items(otherUserId);

        WishlistAddResult result = add(item("레더 자...", 50_000, T2));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(items(otherUserId)).isEqualTo(others);
    }

    @Test
    @DisplayName("브랜드가 없는 잘린 이름은 브랜드 없는 같은 이름하고만 같은 상품이다")
    void add_withoutBrand_pairsOnlyWithSameName() {
        add(userId, item(null, "레더 자켓 블랙", 50_000, T1), item("브랜드", "레더 자...", 50_000, T1));

        assertThat(add(item(null, "레더 자...", 50_000, T2)).status())
                .isEqualTo(WishlistAddStatus.ADDED);
        assertThat(add(item(null, "레더 자...", 50_000, T3)).status())
                .isEqualTo(WishlistAddStatus.ALREADY_IN);
    }

    @Test
    @DisplayName("다시 찍은 분류는 전체 이름과 같은 규칙으로 반영한다")
    void add_recapturedCategory_isApplied() {
        add(item("레더 자...", 50_000, T1));

        WishlistAddResult result =
                add(
                        new WishlistAddItemRequest(
                                "브랜드",
                                "레더 자...",
                                ProductCategory.OUTER,
                                "자켓",
                                50_000,
                                null,
                                T2,
                                false,
                                false));

        assertThat(result.item().category()).isEqualTo(ProductCategory.OUTER);
    }

    // ── 가격 기록 ──

    @Test
    @DisplayName("잘린 이름의 가격은 새로 담든 이어지든 다시 찍든 가격 기록에 넣지 않는다")
    void add_truncatedName_leavesNoPriceRecord() {
        add(userId, screen("50000 60000", T1));
        add(userId, screen("50000 55000", T2));
        assertThat(records()).isEmpty();
        add(otherUserId, item("니트 크림", 30_000, T1));

        assertThat(add(item("니트 크...", 29_000, T1)).item().name()).isEqualTo("니트 크림");
        add(item("니트 크...", 28_000, T2));

        assertThat(records()).containsExactly("니트 크림 30000 USER_CAPTURE");
    }

    @Test
    @DisplayName("이상한 가격이면 이어진 상품의 기록과 견줘 묻고, [맞아요]를 눌러도 기록하지 않는다")
    void confirmPrice_linkedTruncatedName_isNotRecorded() {
        add(otherUserId, item("레더 자켓 블랙", 60_000, T1));

        WishlistAddItemRequest request = item("레더 자...", 20_000, T1);
        WishlistAddResult result = add(request);
        assertThat(result.priceCheck()).isEqualTo(new PriceCheckResponse(60_000));
        assertThat(add(request).priceCheck()).isEqualTo(new PriceCheckResponse(60_000));
        WishlistItemResponse confirmed =
                wishlistService.confirmPrice(userId, result.item().id(), 20_000);

        assertThat(confirmed.priceCheck()).isNull();
        assertThat(records()).containsExactly("레더 자켓 블랙 60000 USER_CAPTURE");
    }

    @Test
    @DisplayName("묶음 키를 빌린 잘린 이름도 이상한 가격이면 묻고, 견줄 기록이 없으면 묻지 않는다")
    void add_borrowedPriceGroup_checksPrice() {
        add(otherUserId, item("레더 자켓 블랙", 60_000, T1), item("레더 자켓 화이트", 60_000, T1));

        WishlistAddResult result = add(item("레더 자...", 20_000, T1));

        assertThat(result.priceCheck()).isEqualTo(new PriceCheckResponse(60_000));
        assertThat(result.item().priceCheck()).isEqualTo(new PriceCheckResponse(60_000));
        assertThat(add(item("셔츠...", 1, T1)).priceCheck()).isNull();
    }

    @Test
    @DisplayName("전체 이름으로 확인을 기다리던 가격을 잘린 이름으로 다시 찍으면, 확인해도 기록하지 않는다")
    void confirmPrice_fullNameThenTruncated_isNotRecorded() {
        add(otherUserId, item("레더 자켓 블랙", 60_000, T1));
        Long itemId = add(item("레더 자켓 블랙", 20_000, T1)).item().id();

        assertThat(add(item("레더 자...", 20_000, T2)).priceCheck())
                .isEqualTo(new PriceCheckResponse(60_000));
        wishlistService.confirmPrice(userId, itemId, 20_000);

        assertThat(records()).containsExactly("레더 자켓 블랙 60000 USER_CAPTURE");
    }

    // ── 한도와 SQL 수 ──

    @Test
    @DisplayName("잘린 이름도 500개 한도를 넘으면 W002로 요청 전체를 취소한다")
    void add_overLimit_cancelsWholeRequest() {
        jdbc.update(
                "insert into products (name, created_at, updated_at)"
                        + " select 'filler ' || n, now(), now() from generate_series(1, 499) n");
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " select ?, id, 'ETC', 1000, now(), now(), false, now(), now() from products",
                userId);
        add(item("레더 자...", 50_000, T1));

        assertThatThrownBy(() -> add(userId, screen("50000 60000", T2)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WISHLIST_LIMIT_EXCEEDED));
        assertThat(items(userId)).hasSize(500);
    }

    @Test
    @DisplayName("잘린 이름 200개를 담아도 상품 저장 말고는 SQL 수가 하나를 담을 때와 같다")
    void add_200TruncatedNames_hasConstantStatements() {
        long one = countStatements(() -> add(createUser(), truncated(0, 1))) - 1;

        long twoHundred = countStatements(() -> add(userId, truncated(1, 201))) - 200;

        assertThat(twoHundred).isEqualTo(one).isEqualTo(10);
    }

    @Test
    @DisplayName("맞는 상품이 하나씩 있거나 여럿씩 있어도 SQL 수는 개수에 따라 늘지 않는다")
    void add_matchedTruncatedNames_hasConstantStatements() {
        jdbc.update(
                "insert into products (brand, name, price_group_key, created_at, updated_at)"
                        + " select '브랜드', '상품 ' || n || '번 ' || color, 'key ' || n, now(), now()"
                        + " from generate_series(0, 200) n,"
                        + " unnest(array['블랙', '화이트']) color"
                        + " where color = '블랙' or n % 2 = 0");

        long two = countStatements(() -> add(createUser(), truncated(0, 2))) - 2;
        long twoHundred = countStatements(() -> add(userId, truncated(0, 200))) - 200;

        assertThat(twoHundred).isEqualTo(two);
        assertThat(count("products where name = '상품 1번...'")).isZero();
        assertThat(priceGroupKey("상품 0번...")).isEqualTo("key 0");
    }

    @Test
    @DisplayName("묶음 키가 달라지지 않으면 잘린 상품 행을 고치지 않는다")
    void add_sameKey_doesNotTouchRow() {
        add(otherUserId, item("레더 자켓 블랙", 50_000, T1), item("레더 자켓 화이트", 60_000, T1));
        add(createUser(), item("레더 자...", 40_000, T1));
        String row = "select xmin::text from products where name = '레더 자...'";
        String before = jdbc.queryForObject(row, String.class);

        add(item("레더 자...", 40_000, T1));

        assertThat(jdbc.queryForObject(row, String.class)).isEqualTo(before);
    }

    private static WishlistAddItemRequest[] truncated(int from, int to) {
        return IntStream.range(from, to)
                .mapToObj(n -> item("상품 " + n + "번...", 1_000, T1))
                .toArray(WishlistAddItemRequest[]::new);
    }

    private static WishlistAddItemRequest[] screen(String salePrices, Instant capturedAt) {
        return Stream.of(numbers(salePrices))
                .map(salePrice -> item("레더 자...", salePrice, capturedAt))
                .toArray(WishlistAddItemRequest[]::new);
    }

    private static Integer[] numbers(String spaceSeparated) {
        return Stream.of(spaceSeparated.split(" ")).map(Integer::valueOf).toArray(Integer[]::new);
    }

    private static WishlistAddItemRequest item(String name, int salePrice, Instant capturedAt) {
        return item("브랜드", name, salePrice, capturedAt);
    }

    private static WishlistAddItemRequest item(
            String brand, String name, int salePrice, Instant capturedAt) {
        return item(brand, name, salePrice, null, capturedAt);
    }

    private static WishlistAddItemRequest item(
            String brand, String name, int salePrice, Integer couponPrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                brand, name, null, null, salePrice, couponPrice, capturedAt, false, false);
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

    private List<String> namesAndPrices(Long owner) {
        return items(owner).stream()
                .map(item -> item.id() + " " + item.name() + " " + item.salePrice())
                .toList();
    }

    private List<Integer> prices() {
        return items(userId).stream().map(WishlistItemResponse::salePrice).toList();
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private void insertProduct(String name) {
        jdbc.update(
                "insert into products (brand, name, created_at, updated_at)"
                        + " values ('브랜드', ?, now(), now())",
                name);
    }

    private List<String> productNames() {
        return jdbc.queryForList("select name from products order by id", String.class);
    }

    private List<String> truncatedNames() {
        return jdbc.queryForList(
                "select truncated_name from wishlist_items where truncated_name is not null",
                String.class);
    }

    private String priceGroupKey(String name) {
        return jdbc.queryForObject(
                "select price_group_key from products where name = ?", String.class, name);
    }

    private List<String> records() {
        return jdbc.queryForList(
                "select concat_ws(' ', p.name, r.sale_price, r.source)"
                        + " from price_records r join products p on p.id = r.product_id"
                        + " order by p.name, r.sale_price, r.source",
                String.class);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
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
}
