package com.salect.global.common.json;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 요청 목록의 최대 개수. 넘으면 나머지를 읽지 않고 읽을 수 없는 요청(400)으로 끝내, 큰 목록이 메모리에 쌓이지 않게 한다. */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@JacksonAnnotationsInside
@JsonDeserialize(using = MaxItemsDeserializer.class)
public @interface MaxItems {

    int value();
}
