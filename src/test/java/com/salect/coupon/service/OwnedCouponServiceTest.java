package com.salect.coupon.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.coupon.dto.OwnedCouponRequest;
import com.salect.coupon.dto.OwnedCouponResponse;
import com.salect.coupon.dto.OwnedCouponsResponse;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 보유 쿠폰의 만료 기준, 순서, 개수 제한, 소유권을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(OwnedCouponService.class)
class OwnedCouponServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 15);
    private static final OwnedCouponRequest RATE_COUPON =
            new OwnedCouponRequest("카드 할인", null, 15, 70_000, 3, 20_000, TODAY);

    @Autowired private OwnedCouponService ownedCouponService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2027-01-15T03:00:00Z"));
        userId = createUser();
        otherUserId = createUser();
    }

    @Test
    @DisplayName("추가한 쿠폰의 모든 값이 저장되어 목록에 그대로 나온다")
    void add_valid_isSaved() {
        OwnedCouponResponse added = ownedCouponService.add(userId, RATE_COUPON);

        assertThat(added)
                .isEqualTo(
                        new OwnedCouponResponse(
                                added.id(), "카드 할인", null, 15, 70_000, 3, 20_000, TODAY));
        assertThat(added.id()).isNotNull();
        assertThat(ownedCouponService.getCoupons(userId))
                .isEqualTo(new OwnedCouponsResponse(List.of(added), List.of()));
    }

    @Test
    @DisplayName("같은 내용의 쿠폰을 여러 장 추가할 수 있다")
    void add_sameContent_keepsBoth() {
        ownedCouponService.add(userId, RATE_COUPON);
        ownedCouponService.add(userId, RATE_COUPON);

        assertThat(ownedCouponService.getCoupons(userId).usable()).hasSize(2);
    }

    @Test
    @DisplayName("탈퇴한 회원이 추가하면 A001이다")
    void add_withdrawnUser_isUnauthorized() {
        assertErrorCode(() -> ownedCouponService.add(999L, RATE_COUPON), ErrorCode.UNAUTHORIZED);
    }

    @Test
    @DisplayName("만료된 쿠폰까지 세어 100개까지 추가되고 101번째는 P002다")
    void add_overLimit_isRejected() {
        fill(userId, 99, TODAY.minusDays(1));
        fill(otherUserId, 100, TODAY);

        ownedCouponService.add(userId, RATE_COUPON);

        assertErrorCode(
                () -> ownedCouponService.add(userId, RATE_COUPON),
                ErrorCode.OWNED_COUPON_LIMIT_EXCEEDED);
        assertThat(countOf(userId)).isEqualTo(100);
    }

    @RepeatedTest(5)
    @DisplayName("99개일 때 동시에 추가해도 하나만 성공하고 나머지는 P002다")
    void add_concurrentlyAtLimit_neverExceeds() throws Exception {
        fill(userId, 99, TODAY);

        List<Object> results =
                Concurrently.run(
                        () -> ownedCouponService.add(userId, RATE_COUPON),
                        () -> ownedCouponService.add(userId, RATE_COUPON),
                        () -> ownedCouponService.add(userId, RATE_COUPON));

        assertThat(results).filteredOn(OwnedCouponResponse.class::isInstance).hasSize(1);
        assertThat(results)
                .filteredOn(BusinessException.class::isInstance)
                .extracting(result -> ((BusinessException) result).getErrorCode())
                .containsExactly(
                        ErrorCode.OWNED_COUPON_LIMIT_EXCEEDED,
                        ErrorCode.OWNED_COUPON_LIMIT_EXCEEDED);
        assertThat(countOf(userId)).isEqualTo(100);
    }

    @Test
    @DisplayName("만료일의 한국 시각 자정 직전까지는 쓸 수 있고, 다음 날 0시부터 만료다")
    void getCoupons_atKoreanMidnight_becomesExpired() {
        Long id = ownedCouponService.add(userId, RATE_COUPON).id();

        clock.set(Instant.parse("2027-01-15T14:59:59.999Z"));
        assertThat(usableIds()).containsExactly(id);
        assertThat(expiredIds()).isEmpty();

        clock.set(Instant.parse("2027-01-15T15:00:00Z"));
        assertThat(usableIds()).isEmpty();
        assertThat(expiredIds()).containsExactly(id);
    }

    @Test
    @DisplayName("쓸 수 있는 쿠폰은 만료일이 가까운 순, 만료된 쿠폰은 최근에 만료된 순이고, 같으면 나중에 추가한 것이 먼저다")
    void getCoupons_manyCoupons_areOrdered() {
        Long later = addUntil(TODAY.plusDays(5));
        Long firstToday = addUntil(TODAY);
        Long secondToday = addUntil(TODAY);
        Long longExpired = addUntil(TODAY.minusDays(9));
        Long firstYesterday = addUntil(TODAY.minusDays(1));
        Long secondYesterday = addUntil(TODAY.minusDays(1));

        assertThat(usableIds()).containsExactly(secondToday, firstToday, later);
        assertThat(expiredIds()).containsExactly(secondYesterday, firstYesterday, longExpired);
    }

    @Test
    @DisplayName("남의 쿠폰은 목록에 나오지 않는다")
    void getCoupons_returnsOwnOnly() {
        ownedCouponService.add(otherUserId, RATE_COUPON);

        assertThat(ownedCouponService.getCoupons(userId))
                .isEqualTo(new OwnedCouponsResponse(List.of(), List.of()));
    }

    @Test
    @DisplayName("만료된 쿠폰도 고칠 수 있고, 보내지 않은 값은 비워진다")
    void update_expiredCoupon_replacesEverything() {
        Long id = ownedCouponService.add(userId, RATE_COUPON).id();
        clock.set(Instant.parse("2027-01-20T03:00:00Z"));
        LocalDate newDate = LocalDate.of(2027, 1, 31);

        OwnedCouponResponse updated =
                ownedCouponService.update(
                        userId,
                        id,
                        new OwnedCouponRequest("생일 할인", 5_000, null, null, null, null, newDate));

        assertThat(updated)
                .isEqualTo(
                        new OwnedCouponResponse(
                                id, "생일 할인", 5_000, null, null, null, null, newDate));
        assertThat(ownedCouponService.getCoupons(userId).usable()).containsExactly(updated);
    }

    @Test
    @DisplayName("없는 쿠폰과 남의 쿠폰을 고치면 P001이고 남의 쿠폰은 그대로다")
    void update_notOwned_isNotFound() {
        OwnedCouponResponse others = ownedCouponService.add(otherUserId, RATE_COUPON);
        OwnedCouponRequest request = until(TODAY.plusDays(1));

        assertErrorCode(
                () -> ownedCouponService.update(userId, others.id(), request),
                ErrorCode.OWNED_COUPON_NOT_FOUND);
        assertErrorCode(
                () -> ownedCouponService.update(userId, 999L, request),
                ErrorCode.OWNED_COUPON_NOT_FOUND);

        assertThat(ownedCouponService.getCoupons(otherUserId).usable()).containsExactly(others);
    }

    @Test
    @DisplayName("고른 쿠폰만 지우고, 없는 쿠폰과 남의 쿠폰은 조용히 넘어간다")
    void delete_deletesOwnOnly() {
        Long usable = addUntil(TODAY);
        Long expired = addUntil(TODAY.minusDays(1));
        Long kept = addUntil(TODAY);
        Long others = ownedCouponService.add(otherUserId, RATE_COUPON).id();

        ownedCouponService.delete(userId, List.of(usable, expired, others, 999L));

        assertThat(usableIds()).containsExactly(kept);
        assertThat(expiredIds()).isEmpty();
        assertThat(countOf(otherUserId)).isEqualTo(1);
    }

    @Test
    @DisplayName("한 번에 100개까지 지울 수 있고, 넘으면 C001이고 하나도 지우지 않는다")
    void delete_moreThan100_isInvalid() {
        Long id = addUntil(TODAY);

        assertErrorCode(
                () -> ownedCouponService.delete(userId, Collections.nCopies(101, id)),
                ErrorCode.INVALID_INPUT_VALUE);
        assertThat(usableIds()).containsExactly(id);

        ownedCouponService.delete(userId, Collections.nCopies(100, id));
        assertThat(usableIds()).isEmpty();
    }

    @Test
    @DisplayName("지울 번호가 비어 있으면 아무 일도 하지 않는다")
    void delete_emptyIds_doesNothing() {
        Long id = addUntil(TODAY);

        ownedCouponService.delete(userId, List.of());

        assertThat(usableIds()).containsExactly(id);
    }

    @RepeatedTest(5)
    @DisplayName("수정과 삭제가 겹치면 수정은 성공하거나 P001로 끝난다")
    void updateAndDelete_concurrently_succeedOrNotFound() throws Exception {
        Long id = addUntil(TODAY);

        List<Object> results =
                Concurrently.run(
                        () -> ownedCouponService.update(userId, id, until(TODAY.plusDays(1))),
                        () -> {
                            ownedCouponService.delete(userId, List.of(id));
                            return "done";
                        });

        if (results.getFirst() instanceof Exception) {
            assertThat(results.getFirst())
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e ->
                                    assertThat(e.getErrorCode())
                                            .isEqualTo(ErrorCode.OWNED_COUPON_NOT_FOUND));
        }
        assertThat(results.get(1)).isEqualTo("done");
        assertThat(countOf(userId)).isZero();
    }

    @Test
    @DisplayName("탈퇴용 삭제는 그 회원의 쿠폰만 모두 지운다")
    void deleteAll_deletesOwnOnly() {
        addUntil(TODAY);
        addUntil(TODAY.minusDays(1));
        ownedCouponService.add(otherUserId, RATE_COUPON);

        ownedCouponService.deleteAll(userId);

        assertThat(countOf(userId)).isZero();
        assertThat(countOf(otherUserId)).isEqualTo(1);
    }

    private Long addUntil(LocalDate validUntil) {
        return ownedCouponService.add(userId, until(validUntil)).id();
    }

    private static OwnedCouponRequest until(LocalDate validUntil) {
        return new OwnedCouponRequest("생일 할인", 3_000, null, null, null, null, validUntil);
    }

    private List<Long> usableIds() {
        return ownedCouponService.getCoupons(userId).usable().stream()
                .map(OwnedCouponResponse::id)
                .toList();
    }

    private List<Long> expiredIds() {
        return ownedCouponService.getCoupons(userId).expired().stream()
                .map(OwnedCouponResponse::id)
                .toList();
    }

    private void fill(Long owner, int size, LocalDate validUntil) {
        jdbc.update(
                "insert into owned_coupons (user_id, name, discount_amount,"
                        + " valid_until, created_at, updated_at)"
                        + " select ?, '카드 할인', 1000, ?, now(), now()"
                        + " from generate_series(1, ?)",
                owner,
                validUntil,
                size);
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private Integer countOf(Long owner) {
        return jdbc.queryForObject(
                "select count(*) from owned_coupons where user_id = ?", Integer.class, owner);
    }

    private static void assertErrorCode(Runnable request, ErrorCode expected) {
        assertThatThrownBy(request::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
