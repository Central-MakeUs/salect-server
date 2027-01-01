package com.salect.wishlist.service;

import com.salect.product.service.ProductCandidate;
import com.salect.product.service.ProductIdentity;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 한 화면에서 찍은, 잘린 이름이 같은 상품들. 한 화면에 함께 보였으므로 서로 다른 상품이다. 이름의 띄어쓰기가 다르면 name은 먼저 온 표기다.
 * captureIndexes는 요청에서의 자리다.
 */
record Screen(ProductCandidate name, Instant capturedAt, List<Integer> captureIndexes) {

    /** 먼저 찍은 화면부터 돌려준다. 전체 이름 캡처는 들어가지 않는다. */
    static List<Screen> of(List<Capture> captures) {
        Map<Key, List<Integer>> indexes =
                IntStream.range(0, captures.size())
                        .filter(i -> captures.get(i).isTruncated())
                        .boxed()
                        .collect(
                                Collectors.groupingBy(
                                        i -> Key.of(captures.get(i)),
                                        LinkedHashMap::new,
                                        Collectors.toList()));
        return indexes.entrySet().stream()
                .map(
                        e ->
                                new Screen(
                                        captures.get(e.getValue().getFirst()).candidate(),
                                        e.getKey().capturedAt(),
                                        e.getValue()))
                .sorted(Comparator.comparing(Screen::capturedAt))
                .toList();
    }

    int size() {
        return captureIndexes.size();
    }

    private record Key(ProductIdentity name, Instant capturedAt) {

        static Key of(Capture capture) {
            return new Key(capture.candidate().identity(), capture.capturedAt());
        }
    }
}
