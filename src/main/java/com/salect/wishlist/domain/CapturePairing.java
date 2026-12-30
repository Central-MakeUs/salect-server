package com.salect.wishlist.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.stream.IntStream;

/**
 * 한 화면에서 찍은, 잘린 이름이 같은 상품들이 이미 담긴 어느 상품인지 가격으로 정한다.
 *
 * <p>방금 찍은 상품은 그새 가격이 바뀌었을 리 없으므로, 가격이 다르면 이어서 찍은 화면의 다른 상품으로 본다.
 *
 * <p>이름으로는 가릴 수 없으므로 확실할 때만 가격을 바꾼다. 같은 캡처를 다시 짝지어도 상품이 늘거나 가격이 바뀌지 않는다.
 */
public final class CapturePairing {

    private final List<Price> captures;
    private final List<Saved> existing;
    private final Pair[] pairs;
    private final boolean[] isPaired;

    private CapturePairing(List<Price> captures, List<Saved> existing) {
        this.captures = captures;
        this.existing = existing;
        this.pairs = new Pair[captures.size()];
        this.isPaired = new boolean[existing.size()];
    }

    /** captures와 같은 순서로 돌려준다. 담긴 상품 하나는 캡처 하나하고만 짝짓는다. */
    public static List<Pair> pair(List<Price> captures, List<Saved> existing) {
        CapturePairing pairing = new CapturePairing(captures, existing);
        pairing.pairSame((capture, saved) -> saved.isPriceSeen() && capture.equals(saved.price()));
        pairing.pairSame((capture, saved) -> saved.isPriceSeen() && saved.isSeenAs(capture));
        // 방금 찍은 상품은 내 화면에서 가격이 그대로일 것이므로, 따라간 가격보다 내가 본 가격을 먼저 견준다
        pairing.pairSame((capture, saved) -> saved.isJustCaptured() && saved.isSeenAs(capture));
        pairing.pairSame((capture, saved) -> saved.isFollowedTo(capture));
        pairing.pairSame((capture, saved) -> saved.isSeenAs(capture));
        pairing.pairRemaining();
        return Arrays.asList(pairing.pairs);
    }

    private void pairSame(BiPredicate<Price, Saved> isSame) {
        for (int capture : remainingCaptures()) {
            for (int saved : remainingExisting()) {
                if (isSame.test(captures.get(capture), existing.get(saved))) {
                    pairs[capture] = new Pair(Kind.SAME, saved);
                    isPaired[saved] = true;
                    break;
                }
            }
        }
    }

    private void pairRemaining() {
        List<Integer> remaining = remainingCaptures();
        Deque<Integer> candidates =
                new ArrayDeque<>(
                        remainingExisting().stream()
                                .filter(saved -> !existing.get(saved).isJustCaptured())
                                .toList());
        boolean isMore = remaining.size() > candidates.size();
        boolean isSamePrice =
                remaining.stream().map(i -> captures.get(i).salePrice()).distinct().count() == 1;
        boolean isChanged = isSamePrice && remaining.size() >= candidates.size();
        // 담긴 상품보다 많은데 가격이 서로 다르면 어느 것이 새 상품인지 모른다. 빠뜨리지 않도록 모두 새로 담는다
        if (isMore && !isChanged) {
            candidates.clear();
        }
        for (int capture : remaining) {
            pairs[capture] =
                    candidates.isEmpty()
                            ? new Pair(Kind.NEW, null)
                            : new Pair(isChanged ? Kind.CHANGED : Kind.UNKNOWN, candidates.poll());
        }
    }

    private List<Integer> remainingCaptures() {
        return IntStream.range(0, pairs.length)
                .filter(i -> Objects.isNull(pairs[i]))
                .boxed()
                .toList();
    }

    private List<Integer> remainingExisting() {
        List<Integer> remaining = new ArrayList<>();
        for (int i = 0; i < isPaired.length; i++) {
            if (!isPaired[i]) {
                remaining.add(i);
            }
        }
        return remaining;
    }

    /** 쿠폰가는 없을 수 있다(null). */
    public record Price(int salePrice, Integer couponPrice) {}

    /**
     * 이미 담긴 상품에서 회원이 마지막으로 본 가격. isJustCaptured는 그 가격을 이번 화면과 거의 같은 때에 찍었는지다. followedPrice는 다른 사람을
     * 따라간 판매가고, 이번 화면을 그보다 나중에 찍어 화면에 그 가격이 보일 수 있을 때만 있다(아니면 null).
     */
    public record Saved(Price price, boolean isJustCaptured, Integer followedPrice) {

        // 지금 가격이 회원이 본 가격인 상품을, 따라간 상품보다 먼저 짝짓는다
        private boolean isPriceSeen() {
            return followedPrice == null;
        }

        private boolean isSeenAs(Price capture) {
            return price.salePrice() == capture.salePrice();
        }

        private boolean isFollowedTo(Price capture) {
            return followedPrice != null && followedPrice == capture.salePrice();
        }
    }

    /** 캡처 하나를 짝지은 결과. existingIndex는 담긴 상품의 자리이고, 새 상품이면 null이다. */
    public record Pair(Kind kind, Integer existingIndex) {}

    public enum Kind {
        /** 이미 담긴 상품이고 판매가가 같다. */
        SAME,
        /** 이미 담긴 상품의 판매가가 바뀌었다. */
        CHANGED,
        /** 담기지 않은 새 상품이다. */
        NEW,
        /** 담긴 상품 중 어느 것인지 모른다. existingIndex는 그 후보 중 하나다. */
        UNKNOWN
    }
}
