package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.domain.Product;
import com.salect.product.dto.AdminPriceRecordItemRequest;
import com.salect.product.dto.AdminPriceRecordRequest;
import com.salect.product.repository.ProductRepository;
import com.salect.product.service.AdminPriceRecordService;
import com.salect.product.service.FoundProducts;
import com.salect.product.service.ProductCandidate;
import com.salect.product.service.ProductService;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 같은 상품을 동시에 담거나 고쳐도 오류, 중복, 잃어버린 수정이 없는지 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistConcurrencyTest {

    private static final Instant CAPTURED_AT = Instant.parse("2026-12-20T05:12:00Z");

    private static final List<WishlistAddItemRequest> ITEMS =
            IntStream.range(0, 30).mapToObj(WishlistConcurrencyTest::item).toList();
    private static final WishlistAddRequest FORWARD = new WishlistAddRequest(ITEMS);
    private static final WishlistAddRequest BACKWARD = new WishlistAddRequest(ITEMS.reversed());

    private static final List<WishlistAddItemRequest> TRUNCATED_ITEMS =
            IntStream.range(0, 30).mapToObj(n -> item("상품 " + n + "번...")).toList();

    // 행을 고치면 유니크 인덱스에 새 항목이 생겨 상품 insert부터 막힌다. 잠그기만 하면 insert는 지나가고 키를 채우는 곳에서 막힌다
    private static final String LOCK_MIDDLE_PRODUCT =
            "do $$ begin perform 1 from products where name = '상품 15' for no key update; end $$";

    @Autowired private WishlistService wishlistService;
    @Autowired private ProductService productService;
    @Autowired private ProductRepository productRepository;
    @Autowired private AdminPriceRecordService adminPriceRecordService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-23T03:00:00Z"));
        userId = createUser();
        otherUserId = createUser();
    }

    @RepeatedTest(10)
    @DisplayName("같은 회원이 같은 상품을 동시에 담으면 하나만 ADDED이고 나머지는 ALREADY_IN이다")
    void add_sameUserConcurrently_createsOneItem() throws Exception {
        WishlistAddRequest request = new WishlistAddRequest(List.of(item(1)));

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.add(userId, request),
                        () -> wishlistService.add(userId, request),
                        () -> wishlistService.add(userId, request));

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(results)
                .flatExtracting(result -> ((WishlistAddResponse) result).results())
                .extracting(result -> ((WishlistAddResult) result).status())
                .containsExactlyInAnyOrder(
                        WishlistAddStatus.ADDED,
                        WishlistAddStatus.ALREADY_IN,
                        WishlistAddStatus.ALREADY_IN);
        assertThat(count("products")).isEqualTo(1);
        assertThat(count("price_records")).isEqualTo(1);
        assertThat(count("wishlist_items")).isEqualTo(1);
    }

    @RepeatedTest(10)
    @DisplayName("여러 회원이 같은 상품들을 서로 반대 순서로 동시에 담아도 교착 없이 상품은 하나씩만 생긴다")
    void add_otherUsersInReverseOrder_doesNotDeadlock() throws Exception {
        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.add(userId, FORWARD),
                        () -> wishlistService.add(otherUserId, BACKWARD));

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("products")).isEqualTo(30);
        assertThat(count("price_records")).isEqualTo(30);
        assertThat(count("wishlist_items")).isEqualTo(60);
    }

    @Test
    @DisplayName("새 상품들을 반대 순서로 담는 두 회원이 모두 중간에서 멈췄다 이어져도 교착이 없다")
    void add_newProductsInReverseOrder_locksInSameOrder() throws Exception {
        List<Object> results =
                addInReverseOrderWhileHolding(
                        "insert into products (brand, name, created_at, updated_at)"
                                + " values ('브랜드', '상품 15', now(), now())");

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("products")).isEqualTo(ITEMS.size());
    }

    @Test
    @DisplayName("이미 있는 상품들의 새 가격을 반대 순서로 남기는 두 회원이 모두 중간에서 멈췄다 이어져도 교착이 없다")
    void add_newPricesInReverseOrder_locksInSameOrder() throws Exception {
        wishlistService.add(createUser(), new WishlistAddRequest(ITEMS));
        jdbc.update("delete from price_records");

        List<Object> results =
                addInReverseOrderWhileHolding(
                        "insert into price_records"
                                + " (id, product_id, sale_price, source, captured_on)"
                                + " select gen_random_uuid(), id, 1000, 'USER_CAPTURE',"
                                + " date '2026-12-20' from products where name = '상품 15'");

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("price_records")).isEqualTo(ITEMS.size());
    }

    @Test
    @DisplayName("키를 채울 상품들을 반대 순서로 담는 두 회원이 모두 중간에서 멈췄다 이어져도 교착 없이 채운다")
    void add_emptyKeysInReverseOrder_locksInSameOrder() throws Exception {
        wishlistService.add(createUser(), new WishlistAddRequest(ITEMS));
        jdbc.update("update products set price_group_key = null");

        List<Object> results = addInReverseOrderWhileHolding(LOCK_MIDDLE_PRODUCT);

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("products where price_group_key is null")).isZero();
    }

    @Test
    @DisplayName("띄어쓰기가 달라 이름 순서가 뒤바뀐 두 회원도 같은 상품들을 같은 순서로 잠근다")
    void add_otherSpacingsChangeNameOrder_locksInSameOrder() throws Exception {
        for (String ending : List.of("", "번...")) {
            List<WishlistAddItemRequest> items =
                    IntStream.range(0, 30).mapToObj(n -> item("상품 " + n + ending)).toList();
            // 이름순으로 가운데 행보다 뒤인 상품 앞에 밑줄을 붙여 맨 앞으로 보낸다
            List<WishlistAddItemRequest> reordered =
                    items.stream()
                            .map(WishlistAddItemRequest::name)
                            .map(
                                    name ->
                                            item(
                                                    name.compareTo("상품 15" + ending) > 0
                                                            ? "_" + name
                                                            : name))
                            .toList();
            wishlistService.add(createUser(), new WishlistAddRequest(items));
            jdbc.update("update products set price_group_key = null");
            jdbc.update(
                    "insert into products (brand, name, price_group_key, created_at, updated_at)"
                            + " select '브랜드', '상품 ' || n || '번 ' || color, 'key ' || n, now(), now()"
                            + " from generate_series(0, 29) n, unnest(array['블랙', '화이트']) color"
                            + " where ? <> ''",
                    ending);

            List<Object> results =
                    runWhileHolding(
                            LOCK_MIDDLE_PRODUCT.replace("상품 15", "상품 15" + ending),
                            () ->
                                    addBoth(
                                            new WishlistAddRequest(items),
                                            new WishlistAddRequest(reordered)));

            assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
            assertThat(count("products where name like '\\_%'")).isZero();
        }
    }

    @RepeatedTest(10)
    @DisplayName("같은 상품들을 색이 안 잡히는 표기와 잡히는 표기로 동시에 담아도 교착이나 오류가 없다")
    void add_renamesConcurrently_doesNotFail() throws Exception {
        WishlistAddRequest plain = new WishlistAddRequest(blackItems("블랙"));
        WishlistAddRequest colored = new WishlistAddRequest(blackItems("_블랙"));
        WishlistAddRequest spaced = new WishlistAddRequest(blackItems(" 블랙").reversed());
        wishlistService.add(createUser(), plain);
        jdbc.update("delete from price_records");
        Long thirdUserId = createUser();
        Long fourthUserId = createUser();

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.add(userId, plain),
                        () -> wishlistService.add(otherUserId, colored),
                        () -> wishlistService.add(thirdUserId, spaced),
                        () ->
                                wishlistService.add(
                                        fourthUserId,
                                        new WishlistAddRequest(plain.items().reversed())));

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        // 다른 회원이 담는 중이라 건너뛴 이름은 다음에 담을 때 바뀐다
        wishlistService.add(userId, colored);
        assertThat(count("products")).isEqualTo(30);
        assertThat(count("products where name like '%번블랙'")).isZero();
        assertThat(count("products where price_group_key like '%블랙'")).isZero();
    }

    @Test
    @DisplayName("이름을 바꿀 상품들을 반대 순서로 담는 두 회원이 모두 중간에서 멈췄다 이어져도 교착 없이 바꾼다")
    void add_renamesInReverseOrder_locksInSameOrder() throws Exception {
        wishlistService.add(createUser(), new WishlistAddRequest(blackItems("블랙")));

        List<Object> results =
                runWhileHolding(
                        LOCK_MIDDLE_PRODUCT.replace("상품 15", "상품 15번블랙"),
                        () ->
                                addBoth(
                                        new WishlistAddRequest(blackItems("_블랙")),
                                        new WishlistAddRequest(blackItems("_블랙").reversed())));

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("products where name like '%번\\_블랙'")).isEqualTo(30);
    }

    @Test
    @DisplayName("이름을 읽은 뒤 다른 요청이 먼저 바꾼 이름과 묶음 키는 덮지 않는다")
    void add_renamedAfterRead_keepsOtherName() throws Exception {
        wishlistService.add(createUser(), new WishlistAddRequest(blackItems("블랙")));

        List<Object> results =
                runWhileHolding(
                        LOCK_MIDDLE_PRODUCT.replace("상품 15", "상품 15번블랙"),
                        () ->
                                addBoth(
                                        new WishlistAddRequest(blackItems("_블랙")),
                                        new WishlistAddRequest(blackItems("_블랙").reversed())),
                        "update products set name = '상품 15번 블랙', price_group_key = '다른 요청의 키'"
                                + " where name = '상품 15번블랙'");

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("products where name = '상품 15번 블랙' and price_group_key = '다른 요청의 키'"))
                .isEqualTo(1);
        assertThat(count("products where name like '%번\\_블랙'")).isEqualTo(29);
    }

    @Test
    @DisplayName("바꿀 이름의 상품을 다른 요청이 넣는 중이면 기다리거나 실패하지 않고 이름을 그대로 둔다")
    void add_sameNameIsBeingInserted_skipsRename() throws Exception {
        List<ProductCandidate> colored = List.of(new ProductCandidate("브랜드", "팬츠_블랙"));

        transactionTemplate.executeWithoutResult(
                status -> {
                    productService.findOrCreate(colored);
                    CompletableFuture.runAsync(
                                    () -> {
                                        jdbc.update(
                                                "insert into products"
                                                        + " (brand, name, created_at, updated_at)"
                                                        + " values ('브랜드', '팬츠블랙', now(), now())");
                                        productService.findOrCreate(colored);
                                    })
                            .orTimeout(10, TimeUnit.SECONDS)
                            .join();
                });

        assertThat(jdbc.queryForList("select name from products", String.class))
                .containsExactlyInAnyOrder("팬츠블랙", "팬츠_블랙");
    }

    @Test
    @DisplayName("같은 요청에서 새 상품을 넣었어도 이름을 바꾸고, 있는 상품만 찾는 다른 요청은 막지 않는다")
    void add_createsAndRenames_isNotBlockedByReaders() {
        productService.findOrCreate(
                List.of(new ProductCandidate("브랜드", "팬츠블랙"), new ProductCandidate("브랜드", "니트")));

        transactionTemplate.executeWithoutResult(
                status -> {
                    productService.findOrCreate(List.of(new ProductCandidate("브랜드", "니트")));
                    CompletableFuture.runAsync(
                                    () ->
                                            productService.findOrCreate(
                                                    List.of(
                                                            new ProductCandidate("브랜드", "새 상품"),
                                                            new ProductCandidate("브랜드", "팬츠_블랙"))))
                            .orTimeout(10, TimeUnit.SECONDS)
                            .join();
                });

        assertThat(jdbc.queryForList("select name from products", String.class))
                .containsExactlyInAnyOrder("팬츠_블랙", "니트", "새 상품");
    }

    @Test
    @DisplayName("이름을 바꾸는 요청을 기다린 뒤 그 이름을 넣어도 오류 없이 바뀐 상품을 쓴다")
    void findOrCreate_waitsForRename_usesRenamedProduct() {
        List<ProductCandidate> colored = List.of(new ProductCandidate("브랜드", "팬츠_블랙"));

        CompletableFuture<FoundProducts> waiting =
                transactionTemplate.execute(
                        status -> {
                            assertThat(productRepository.tryLockRenaming()).isTrue();
                            CompletableFuture<FoundProducts> started =
                                    CompletableFuture.supplyAsync(
                                            () -> productService.findOrCreate(colored));
                            awaitBlockedRequests(1);
                            jdbc.update(
                                    "insert into products (brand, name, created_at, updated_at)"
                                            + " values ('브랜드', '팬츠_블랙', now(), now())");
                            return started;
                        });

        FoundProducts found = waiting.orTimeout(10, TimeUnit.SECONDS).join();
        assertThat(found.createdCount()).isZero();
        assertThat(found.products()).extracting(Product::getName).containsExactly("팬츠_블랙");
        assertThat(count("products")).isEqualTo(1);
    }

    @Test
    @DisplayName("빈 키를 읽은 뒤 다른 서버가 먼저 채운 키는 덮지 않는다")
    void add_keyFilledAfterRead_keepsFilledKey() throws Exception {
        wishlistService.add(createUser(), new WishlistAddRequest(ITEMS));
        jdbc.update("update products set price_group_key = null");

        List<Object> results =
                addInReverseOrderWhileHolding(
                        LOCK_MIDDLE_PRODUCT,
                        "update products set price_group_key = '다른 서버의 키' where name = '상품 15'");

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("products where price_group_key is null")).isZero();
        assertThat(count("products where name = '상품 15' and price_group_key = '다른 서버의 키'"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("새 잘린 이름들을 반대 순서로 담는 두 회원이 모두 중간에서 멈췄다 이어져도 교착이 없다")
    void add_newTruncatedNamesInReverseOrder_locksInSameOrder() throws Exception {
        List<Object> results =
                runWhileHolding(
                        "insert into products (brand, name, created_at, updated_at)"
                                + " values ('브랜드', '상품 15번...', now(), now())",
                        this::addTruncatedForwardAndBackward);

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("products")).isEqualTo(30);
        assertThat(count("price_records")).isZero();
    }

    @Test
    @DisplayName("같은 잘린 이름들의 묶음 키를 반대 순서로 바꾸는 두 회원이 모두 중간에서 멈췄다 이어져도 교착이 없다")
    void add_changedTruncatedKeysInReverseOrder_locksInSameOrder() throws Exception {
        wishlistService.add(createUser(), new WishlistAddRequest(TRUNCATED_ITEMS));
        jdbc.update(
                "insert into products (brand, name, price_group_key, created_at, updated_at)"
                        + " select '브랜드', '상품 ' || n || '번 ' || color, 'key ' || n, now(), now()"
                        + " from generate_series(0, 29) n, unnest(array['블랙', '화이트']) color");

        List<Object> results =
                runWhileHolding(
                        LOCK_MIDDLE_PRODUCT.replace("상품 15", "상품 15번..."),
                        this::addTruncatedForwardAndBackward);

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("products where name like '%...' and price_group_key like 'key %'"))
                .isEqualTo(30);
    }

    @RepeatedTest(10)
    @DisplayName("같은 회원이 똑같은 잘린 이름 둘을 찍은 화면을 동시에 담아도 두 개만 담긴다")
    void add_sameTruncatedScreenConcurrently_addsOnce() throws Exception {
        WishlistAddRequest screen =
                new WishlistAddRequest(List.of(TRUNCATED_ITEMS.get(1), TRUNCATED_ITEMS.get(1)));

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.add(userId, screen),
                        () -> wishlistService.add(userId, screen),
                        () -> wishlistService.add(userId, screen));

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
        assertThat(count("wishlist_items")).isEqualTo(2);
    }

    @RepeatedTest(10)
    @DisplayName("다시 담기와 수정이 겹쳐도 새 가격과 고친 이름이 모두 남는다")
    void addAndUpdate_concurrently_keepBothChanges() throws Exception {
        Long itemId =
                wishlistService
                        .add(userId, new WishlistAddRequest(List.of(item(1))))
                        .results()
                        .getFirst()
                        .item()
                        .id();
        WishlistAddItemRequest newer =
                new WishlistAddItemRequest(
                        "브랜드",
                        "상품 1",
                        null,
                        null,
                        900,
                        null,
                        CAPTURED_AT.plusSeconds(1),
                        false,
                        false);

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.add(userId, new WishlistAddRequest(List.of(newer))),
                        () ->
                                wishlistService.update(
                                        userId,
                                        itemId,
                                        new WishlistUpdateRequest("내 이름", null, null, null, null)));

        assertThat(results).doesNotHaveAnyElementsOfTypes(Exception.class);
        WishlistItemResponse saved = wishlistService.getItems(userId).items().getFirst();
        assertThat(saved.salePrice()).isEqualTo(900);
        assertThat(saved.name()).isEqualTo("내 이름");
    }

    @RepeatedTest(10)
    @DisplayName("다시 담기와 삭제가 겹쳐도 오류가 없다")
    void addAndDelete_concurrently_succeed() throws Exception {
        WishlistAddRequest first = new WishlistAddRequest(List.of(item(1)));
        Long itemId = wishlistService.add(userId, first).results().getFirst().item().id();
        WishlistAddRequest newer =
                new WishlistAddRequest(
                        List.of(
                                new WishlistAddItemRequest(
                                        "브랜드",
                                        "상품 1",
                                        null,
                                        null,
                                        900,
                                        null,
                                        CAPTURED_AT.plusSeconds(1),
                                        false,
                                        false)));

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.add(userId, newer),
                        () -> {
                            wishlistService.delete(userId, List.of(itemId));
                            return "done";
                        });

        assertThat(results).doesNotHaveAnyElementsOfTypes(Exception.class);
    }

    @RepeatedTest(10)
    @DisplayName("같은 가격을 동시에 여러 번 확인해도 오류 없이 한 건만 남는다")
    void confirmPrice_severalTimesConcurrently_recordsOnce() throws Exception {
        Long itemId = addWaitingItem(userId);

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.confirmPrice(userId, itemId, 400),
                        () -> wishlistService.confirmPrice(userId, itemId, 400),
                        () -> wishlistService.confirmPrice(userId, itemId, 400));

        assertThat(results).hasOnlyElementsOfType(WishlistItemResponse.class);
        assertThat(count("price_records where source = 'USER_CONFIRMED'")).isEqualTo(1);
    }

    @RepeatedTest(10)
    @DisplayName("두 회원이 같은 가격을 동시에 확인해도 오류 없이 한 건만 남는다")
    void confirmPrice_byTwoUsers_recordsOnce() throws Exception {
        Long mine = addWaitingItem(userId);
        Long others = addWaitingItem(otherUserId);

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.confirmPrice(userId, mine, 400),
                        () -> wishlistService.confirmPrice(otherUserId, others, 400));

        assertThat(results).hasOnlyElementsOfType(WishlistItemResponse.class);
        assertThat(count("price_records where source = 'USER_CONFIRMED'")).isEqualTo(1);
    }

    @RepeatedTest(10)
    @DisplayName("확인과 수정이 겹쳐도 오류가 없고 고친 가격은 기록되지 않는다")
    void confirmPriceAndUpdate_concurrently_neverRecordsEditedPrice() throws Exception {
        Long itemId = addWaitingItem(userId);

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.confirmPrice(userId, itemId, 400),
                        () ->
                                wishlistService.update(
                                        userId,
                                        itemId,
                                        new WishlistUpdateRequest(null, 450, null, null, null)));

        assertThat(results).hasOnlyElementsOfType(WishlistItemResponse.class);
        assertThat(wishlistService.getItems(userId).items().getFirst().salePrice()).isEqualTo(450);
        assertThat(count("price_records where sale_price = 450")).isZero();
    }

    @RepeatedTest(10)
    @DisplayName("확인과 삭제가 겹치면 확인은 성공하거나 W001로 끝난다")
    void confirmPriceAndDelete_concurrently_succeedOrNotFound() throws Exception {
        Long itemId = addWaitingItem(userId);

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.confirmPrice(userId, itemId, 400),
                        () -> {
                            wishlistService.delete(userId, List.of(itemId));
                            return "done";
                        });

        if (results.getFirst() instanceof Exception) {
            assertThat(results.getFirst())
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e ->
                                    assertThat(e.getErrorCode())
                                            .isEqualTo(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
        } else {
            assertThat(results.getFirst()).isInstanceOf(WishlistItemResponse.class);
        }
        assertThat(results.get(1)).isEqualTo("done");
        assertThat(count("wishlist_items where user_id = " + userId)).isZero();
    }

    @Test
    @DisplayName("같은 상품들의 최근 가격을 반대 순서로 바꾸는 두 회원이 모두 중간에서 멈췄다 이어져도 교착이 없다")
    void add_latestPricesInReverseOrder_locksInSameOrder() throws Exception {
        wishlistService.add(createUser(), new WishlistAddRequest(ITEMS));

        List<Object> results =
                addInReverseOrderWhileHolding(
                        "do $$ begin perform 1 from product_prices where product_id ="
                                + " (select id from products where name = '상품 15')"
                                + " for update; end $$");

        assertThat(results).hasOnlyElementsOfType(WishlistAddResponse.class);
    }

    @RepeatedTest(3)
    @DisplayName("여러 회원이 같은 상품 200개를 동시에 담고 고치고 등록해도 교착이 없고, 가장 나중 가격과 고친 가격이 모두 남는다")
    void addUpdateRegister_200ItemsConcurrently_loseNothing() throws Exception {
        List<Long> itemIds =
                wishlistService.add(userId, prices(1_000, 0, false)).results().stream()
                        .map(result -> result.item().id())
                        .toList();
        wishlistService.add(otherUserId, prices(1_000, 0, true));
        Long third = createUser();

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.add(otherUserId, prices(900, 60, true)),
                        () -> wishlistService.add(third, prices(800, 120, false)),
                        () -> wishlistService.add(createUser(), prices(950, 30, true)),
                        () -> register(700),
                        () -> {
                            for (Long itemId : itemIds.subList(0, 20)) {
                                wishlistService.update(
                                        userId,
                                        itemId,
                                        new WishlistUpdateRequest(null, 555, null, null, null));
                            }
                            return "done";
                        },
                        () -> {
                            for (Long itemId : itemIds.subList(20, 40)) {
                                wishlistService.update(
                                        userId,
                                        itemId,
                                        new WishlistUpdateRequest("내 이름", null, null, null, null));
                            }
                            return wishlistService.getItems(userId);
                        });

        assertThat(results).doesNotHaveAnyElementsOfTypes(Exception.class);
        assertThat(count("product_prices where sale_price = 800")).isEqualTo(200);
        List<WishlistItemResponse> items = wishlistService.getItems(userId).items();
        assertThat(items).filteredOn(item -> item.salePrice() == 555).hasSize(20);
        assertThat(items).filteredOn(item -> item.salePrice() == 800).hasSize(180);
        assertThat(items).filteredOn(item -> item.name().equals("내 이름")).hasSize(20);
        for (Long owner : List.of(otherUserId, third)) {
            assertThat(wishlistService.getItems(owner).items())
                    .hasSize(200)
                    .allMatch(item -> item.salePrice() == 800);
        }
    }

    @RepeatedTest(10)
    @DisplayName("두 회원이 다른 날의 비슷한 가격을 동시에 확인해도 최근 가격에 반영된다")
    void confirmPrice_onOtherDaysConcurrently_updatesLatestPrice() throws Exception {
        Long mine = addWaitingItem(userId);
        Long others =
                addWaitingItem(otherUserId, CAPTURED_AT.plusSeconds(TimeUnit.DAYS.toSeconds(1)));

        List<Object> results =
                Concurrently.run(
                        () -> wishlistService.confirmPrice(userId, mine, 400),
                        () -> wishlistService.confirmPrice(otherUserId, others, 400));

        assertThat(results).hasOnlyElementsOfType(WishlistItemResponse.class);
        assertThat(count("price_records where source = 'USER_CONFIRMED'")).isEqualTo(2);
        assertThat(count("product_prices where sale_price = 400")).isEqualTo(1);
    }

    private Object register(int salePrice) {
        return adminPriceRecordService.register(
                new AdminPriceRecordRequest(
                        IntStream.range(0, 200)
                                .mapToObj(
                                        n ->
                                                new AdminPriceRecordItemRequest(
                                                        "브랜드",
                                                        "상품 " + n,
                                                        salePrice,
                                                        null,
                                                        LocalDate.of(2026, 12, 20)))
                                .toList()));
    }

    private static WishlistAddRequest prices(int salePrice, int secondsLater, boolean isReversed) {
        List<WishlistAddItemRequest> items =
                IntStream.range(0, 200)
                        .mapToObj(
                                n ->
                                        new WishlistAddItemRequest(
                                                "브랜드",
                                                "상품 " + n,
                                                null,
                                                null,
                                                salePrice,
                                                null,
                                                CAPTURED_AT.plusSeconds(secondsLater),
                                                false,
                                                false))
                        .toList();
        return new WishlistAddRequest(isReversed ? items.reversed() : items);
    }

    // 1,000원 기록이 있는 상품을 400원에 담아 확인을 기다리게 한다
    private Long addWaitingItem(Long owner) {
        return addWaitingItem(owner, CAPTURED_AT);
    }

    private Long addWaitingItem(Long owner, Instant capturedAt) {
        wishlistService.add(createUser(), new WishlistAddRequest(List.of(item(1))));
        WishlistAddItemRequest outlier =
                new WishlistAddItemRequest(
                        "브랜드", "상품 1", null, null, 400, null, capturedAt, false, false);
        WishlistAddResult result =
                wishlistService
                        .add(owner, new WishlistAddRequest(List.of(outlier)))
                        .results()
                        .getFirst();
        assertThat(result.priceCheck()).isNotNull();
        return result.item().id();
    }

    /**
     * 가운데 행(상품 15)을 넣거나 잠근 트랜잭션을 열어 둔 채 두 회원이 반대 순서로 담게 하고, 둘 다 막힌 뒤에 beforeCommit을 실행하고 커밋한다. 잠그는
     * 순서가 요청 순서를 따르면 양 끝에서 시작한 두 요청이 서로가 이미 잠근 행을 기다려 반드시 교착된다.
     */
    private List<Object> addInReverseOrderWhileHolding(String holdMiddleRow, String... beforeCommit)
            throws Exception {
        return runWhileHolding(holdMiddleRow, this::addForwardAndBackward, beforeCommit);
    }

    private List<Object> runWhileHolding(
            String holdMiddleRow, Supplier<List<Object>> requests, String... beforeCommit)
            throws Exception {
        CompletableFuture<List<Object>> adding =
                transactionTemplate.execute(
                        status -> {
                            jdbc.execute(holdMiddleRow);
                            CompletableFuture<List<Object>> started =
                                    CompletableFuture.supplyAsync(requests);
                            awaitBlockedRequests(2);
                            Stream.of(beforeCommit).forEach(jdbc::execute);
                            return started;
                        });
        return adding.get(20, TimeUnit.SECONDS);
    }

    private List<Object> addForwardAndBackward() {
        return addBoth(FORWARD, BACKWARD);
    }

    private List<Object> addTruncatedForwardAndBackward() {
        return addBoth(
                new WishlistAddRequest(TRUNCATED_ITEMS),
                new WishlistAddRequest(TRUNCATED_ITEMS.reversed()));
    }

    private List<Object> addBoth(WishlistAddRequest mine, WishlistAddRequest others) {
        try {
            return Concurrently.run(
                    () -> wishlistService.add(userId, mine),
                    () -> wishlistService.add(otherUserId, others));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void awaitBlockedRequests(int count) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (count("pg_locks where not granted") < count) {
            assertThat(System.nanoTime()).as("요청이 모두 막혀야 한다").isLessThan(deadline);
            Thread.onSpinWait();
        }
    }

    private static List<WishlistAddItemRequest> blackItems(String ending) {
        return IntStream.range(0, 30).mapToObj(n -> item("상품 " + n + "번" + ending)).toList();
    }

    private static WishlistAddItemRequest item(int number) {
        return item("상품 " + number);
    }

    private static WishlistAddItemRequest item(String name) {
        return new WishlistAddItemRequest(
                "브랜드", name, null, null, 1_000, null, CAPTURED_AT, false, false);
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
