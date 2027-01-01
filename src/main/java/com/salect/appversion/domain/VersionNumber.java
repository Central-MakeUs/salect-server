package com.salect.appversion.domain;

import java.util.Comparator;

/** 1.2.3 형식의 앱 버전. 글자가 아니라 숫자로 비교한다(1.10.0은 1.9.0보다 높다). */
public record VersionNumber(int major, int minor, int patch) implements Comparable<VersionNumber> {

    /** 숫자마다 9자리까지라 int를 넘지 않는다. 같은 버전을 두 가지로 적지 못하게 앞자리 0은 받지 않는다. */
    public static final String REGEX =
            "(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})";

    private static final Comparator<VersionNumber> ORDER =
            Comparator.comparingInt(VersionNumber::major)
                    .thenComparingInt(VersionNumber::minor)
                    .thenComparingInt(VersionNumber::patch);

    public static boolean isValid(String value) {
        return value != null && value.matches(REGEX);
    }

    /** {@link #REGEX}에 맞는 값만 넘긴다. */
    public static VersionNumber parse(String value) {
        String[] numbers = value.split("\\.");
        return new VersionNumber(
                Integer.parseInt(numbers[0]),
                Integer.parseInt(numbers[1]),
                Integer.parseInt(numbers[2]));
    }

    @Override
    public int compareTo(VersionNumber other) {
        return ORDER.compare(this, other);
    }
}
