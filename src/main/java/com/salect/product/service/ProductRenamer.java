package com.salect.product.service;

import com.salect.product.domain.Product;
import com.salect.product.repository.ProductRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 상품의 이름을 같은 상품의 다른 표기로 바꾼다. 읽은 상품은 바로, DB는 커밋 직전에 바꾼다.
 *
 * <p>이름은 유니크 제약의 열이라 바꾸면 그 상품을 참조하는 행을 넣는 요청까지 커밋할 때까지 기다린다. 잠근 채 다른 행을 기다리면 그 요청과 교착될 수 있으므로, 마지막에
 * 바꾸고 기다려야 하는 상품은 건너뛴다. 건너뛴 이름은 다음에 담을 때 바뀐다.
 */
@Component
@RequiredArgsConstructor
class ProductRenamer {

    private final ProductRepository productRepository;
    private final Clock clock;

    /** 트랜잭션 안에서 부른다. */
    void rename(Map<Product, ProductCandidate> newNames) {
        if (newNames.isEmpty()) {
            return;
        }
        List<Rename> renames =
                newNames.entrySet().stream()
                        .map(entry -> Rename.of(entry.getKey(), entry.getValue()))
                        .toList();
        newNames.forEach(
                (product, newName) ->
                        product.rename(newName.name(), ProductService.priceGroupKeyOf(newName)));
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        save(renames);
                    }
                });
    }

    private void save(List<Rename> renames) {
        // 같은 이름의 상품이 있는지는 잠금을 얻은 뒤의 새 쿼리로 본다. 한 쿼리로 합치면 잠금을 얻기 직전에 커밋된 상품이 보이지 않는다
        if (productRepository.tryLockRenaming()) {
            productRepository.renameAll(
                    renames.stream().map(Rename::productId).toArray(Long[]::new),
                    renames.stream().map(Rename::oldName).toArray(String[]::new),
                    renames.stream().map(Rename::newName).toArray(String[]::new),
                    renames.stream().map(Rename::priceGroupKey).toArray(String[]::new),
                    clock.instant());
        }
    }

    private record Rename(Long productId, String oldName, String newName, String priceGroupKey) {

        static Rename of(Product product, ProductCandidate newName) {
            return new Rename(
                    product.getId(),
                    product.getName(),
                    newName.name(),
                    ProductService.priceGroupKeyOf(newName));
        }
    }
}
