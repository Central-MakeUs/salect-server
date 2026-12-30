package com.salect.wishlist.domain;

/** 분류가 어디서 왔는지. 뒤에 있을수록 믿을 만해, 앞의 것이 뒤의 것을 덮지 못한다. */
public enum CategorySource {
    /** 앱이 읽지 못해 서버가 채웠다. 채우지 못한 ETC도 포함한다. */
    GUESSED,
    /** 앱이 캡처에서 읽었다. */
    CAPTURED,
    /** 회원이 바꿨다. */
    EDITED;

    boolean canReplace(CategorySource current) {
        return compareTo(current) >= 0;
    }
}
