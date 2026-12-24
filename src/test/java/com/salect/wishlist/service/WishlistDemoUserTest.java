package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistPriceRecordResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 데모 회원이 담거나 확인한 가격은 공용 가격 기록에 들어가지 않고, 화면에 주는 값은 일반 회원과 같은지 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistDemoUserTest {

    private static final PriceCheckResponse USUALLY_60000 = new PriceCheckResponse(60_000);

    @Autowired private WishlistService wishlistService;
    @Autowired private WishlistPriceRecordService priceRecordService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;

    private Long demoUserId;
    private Long userId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-23T03:00:00Z"));
        demoUserId = createUser(true);
        userId = createUser(false);
    }

    @Test
    @DisplayName("데모 회원이 담은 가격은 기록하지 않고, 다시 캡처해도 기록하지 않는다")
    void add_demoUser_isNotRecorded() {
        WishlistAddResult first = add(demoUserId, "니트", 60_000, "2026-12-20");
        WishlistAddResult second = add(demoUserId, "니트", 59_000, "2026-12-21");

        assertThat(first.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(second.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(second.previousSalePrice()).isEqualTo(60_000);
        assertThat(recordCount()).isZero();
    }

    @Test
    @DisplayName("데모 회원이 이상한 가격을 담으면 일반 회원처럼 묻고, 확인하면 기록 없이 대기만 풀린다")
    void confirmPrice_demoUser_stopsAskingWithoutRecord() {
        add(userId, "니트", 60_000, "2026-12-19");
        WishlistAddResult added = add(demoUserId, "니트", 30_000, "2026-12-20");
        assertThat(added.priceCheck()).isEqualTo(USUALLY_60000);

        WishlistItemResponse confirmed =
                wishlistService.confirmPrice(demoUserId, added.item().id(), 30_000);

        assertThat(confirmed)
                .isEqualTo(wishlistService.getItems(demoUserId).items().getFirst())
                .extracting(WishlistItemResponse::salePrice)
                .isEqualTo(30_000);
        assertThat(add(demoUserId, "니트", 30_000, "2026-12-20").priceCheck()).isNull();
        assertThat(recordCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("데모 회원의 담은 날은 가격이 다른 회원의 기록에 붙지 않는다")
    void getPriceRecords_demoUser_doesNotMarkOthersRecord() {
        add(userId, "니트", 60_000, "2026-12-20");
        Long itemId = add(demoUserId, "니트", 50_000, "2026-12-20").item().id();

        assertThat(addedDays(itemId)).containsExactly(false);
    }

    @Test
    @DisplayName("데모 회원이 처음 담은 가격을 확인해도 담은 날은 다른 회원의 기록에 붙지 않는다")
    void getPriceRecords_demoUserConfirmed_doesNotMarkOthersRecord() {
        add(userId, "니트", 60_000, "2026-12-20");
        Long itemId = add(demoUserId, "니트", 30_000, "2026-12-20").item().id();

        wishlistService.confirmPrice(demoUserId, itemId, 30_000);

        assertThat(addedDays(itemId)).containsExactly(false);
    }

    private Long createUser(boolean isDemo) {
        return jdbc.queryForObject(
                "insert into users (is_demo, created_at, updated_at) values (?, now(), now())"
                        + " returning id",
                Long.class,
                isDemo);
    }

    private WishlistAddResult add(Long owner, String name, int salePrice, String day) {
        return wishlistService
                .add(
                        owner,
                        new WishlistAddRequest(
                                List.of(
                                        new WishlistAddItemRequest(
                                                "브랜드",
                                                name,
                                                null,
                                                null,
                                                salePrice,
                                                null,
                                                Instant.parse(day + "T01:00:00Z"),
                                                false,
                                                false))))
                .results()
                .getFirst();
    }

    private List<Boolean> addedDays(Long itemId) {
        return priceRecordService.getPriceRecords(demoUserId, itemId).records().stream()
                .map(WishlistPriceRecordResponse::isAddedDay)
                .toList();
    }

    private Integer recordCount() {
        return jdbc.queryForObject("select count(*) from price_records", Integer.class);
    }
}
