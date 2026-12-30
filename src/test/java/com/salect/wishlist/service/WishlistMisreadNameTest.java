package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.product.dto.AdminPriceRecordItemRequest;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 색 단어가 잘못 읽힌 캡처를 담는 규칙을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistMisreadNameTest {

    private static final Instant NOW = Instant.parse("2026-12-23T03:00:00Z");
    private static final Instant T1 = Instant.parse("2026-12-20T05:00:00Z");
    private static final Instant T2 = T1.plus(1, ChronoUnit.DAYS);

    @Autowired private WishlistService wishlistService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;

    private Long userId;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        userId =
                jdbc.queryForObject(
                        "insert into users (created_at, updated_at)"
                                + " values (now(), now()) returning id",
                        Long.class);
    }

    @Test
    @DisplayName("고친 이름으로 담고, 제대로 읽힌 캡처와 같은 상품으로 본다")
    void add_misreadColor_isSameItemAsCorrect() {
        WishlistAddResult misread = add("울 니트 챠골", T1);
        WishlistAddResult correct = add("울 니트 차콜", T2);

        assertThat(misread.item().name()).isEqualTo("울 니트 차콜");
        assertThat(misread.item().colorName()).isEqualTo("차콜");
        assertThat(correct.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(jdbc.queryForList("select name from products", String.class))
                .containsExactly("울 니트 차콜");
    }

    @Test
    @DisplayName("잘못 읽힌 색에서 잘린 이름도 고쳐, 나중에 캡처한 전체 이름과 잇는다")
    void add_truncatedAtMisreadColor_isLinkedToFullName() {
        WishlistAddResult truncated = add("울 니트 챠골…", T1);
        WishlistAddResult full = add("울 니트 챠골 팬츠", T2);

        assertThat(truncated.item().name()).isEqualTo("울 니트 차콜...");
        assertThat(full.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(full.item().name()).isEqualTo("울 니트 차콜 팬츠");
    }

    @Test
    @DisplayName("틀린 이름과 맞는 이름을 한 번에 보내면 상품 하나로 담는다")
    void add_misreadAndCorrectTogether_isOneItem() {
        assertThat(
                        wishlistService
                                .add(
                                        userId,
                                        new WishlistAddRequest(
                                                List.of(item("울 니트 챠골", T1), item("울 니트 차콜", T2))))
                                .results())
                .extracting(WishlistAddResult::status)
                .containsExactly(WishlistAddStatus.ADDED, WishlistAddStatus.ALREADY_IN);
    }

    @Test
    @DisplayName("예시 조합의 상품도 고친다")
    void sampleItem_misreadColor_isCorrected() {
        assertThat(new SampleCombinationItemRequest("브랜드", "울 니트 챠골", null, 50_000, null).name())
                .isEqualTo("울 니트 차콜");
    }

    @Test
    @DisplayName("회원이 고친 이름과 운영진이 등록한 이름은 적은 그대로 둔다")
    void typedNames_areKept() {
        assertThat(new WishlistUpdateRequest("울 니트 챠골", null, null, null, null).name())
                .isEqualTo("울 니트 챠골");
        assertThat(
                        new AdminPriceRecordItemRequest(
                                        "브랜드", "울 니트 챠골", 50_000, null, LocalDate.of(2026, 12, 20))
                                .name())
                .isEqualTo("울 니트 챠골");
    }

    private WishlistAddResult add(String name, Instant capturedAt) {
        return wishlistService
                .add(userId, new WishlistAddRequest(List.of(item(name, capturedAt))))
                .results()
                .getFirst();
    }

    private static WishlistAddItemRequest item(String name, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", name, null, null, 50_000, null, capturedAt, null, null);
    }
}
