package com.salect.global.config;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.jackson.JacksonComponent;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * 응답의 모든 시각(Instant)을 UTC·초 단위 ISO-8601로 내보낸다. 예: {@code 2026-12-22T05:12:00Z} (컨벤션 5.6).
 *
 * <p>Swift의 기본 {@code .iso8601} 디코더는 타임존이 없거나 소수점 초가 붙으면 실패하므로 초 아래는 버린다.
 */
@JacksonComponent
public class UtcInstantSerializer extends StdSerializer<Instant> {

    public UtcInstantSerializer() {
        super(Instant.class);
    }

    @Override
    public void serialize(Instant value, JsonGenerator gen, SerializationContext context) {
        gen.writeString(
                DateTimeFormatter.ISO_INSTANT.format(value.truncatedTo(ChronoUnit.SECONDS)));
    }
}
