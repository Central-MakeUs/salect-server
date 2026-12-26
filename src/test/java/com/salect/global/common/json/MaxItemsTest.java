package com.salect.global.common.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class MaxItemsTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static int createdCount;

    @BeforeEach
    void setUp() {
        createdCount = 0;
    }

    @Test
    @DisplayName("최대 개수까지는 원소의 타입대로 읽고, null인 원소와 null인 목록은 그대로 둔다")
    void read_upToMax_isRead() {
        assertThat(read("{\"items\": [{\"name\": \"a\"}, null, {}]}").items())
                .containsExactly(new Item("a"), null, new Item(null));
        assertThat(read("{\"items\": []}").items()).isEmpty();
        assertThat(read("{\"items\": null}").items()).isNull();
        assertThat(read("{}").items()).isNull();
    }

    @Test
    @DisplayName("필드마다 최대 개수를 따로 정한다")
    void read_eachField_hasOwnMax() {
        assertThat(read("{\"numbers\": [1]}").numbers()).containsExactly(1);

        assertThatThrownBy(() -> read("{\"numbers\": [1, 2]}"))
                .isInstanceOf(JacksonException.class);
    }

    @Test
    @DisplayName("최대 개수를 넘으면 넘은 원소를 만들지 않고 멈추며, 오류에 값을 남기지 않는다")
    void read_overMax_stopsWithoutCreatingItem() {
        assertThatThrownBy(() -> read("{\"items\": [{}, {}, {}, {\"name\": \"비밀\"}, {}]}"))
                .isInstanceOf(JacksonException.class)
                .hasMessageContaining("3개")
                .hasMessageNotContaining("비밀");

        assertThat(createdCount).isEqualTo(3);
    }

    @Test
    @DisplayName("null인 원소도 세고, 넘은 뒤의 본문은 읽지 않는다")
    void read_overMaxWithNulls_doesNotReadRest() {
        byte[] body =
                ("{\"items\": [" + "null,".repeat(200_000) + "null]}")
                        .getBytes(StandardCharsets.UTF_8);
        ByteArrayInputStream stream = new ByteArrayInputStream(body);

        assertThatThrownBy(() -> MAPPER.readValue(stream, Request.class))
                .isInstanceOf(JacksonException.class);

        // 파서가 한 번에 채우는 버퍼만큼은 먼저 읽는다
        assertThat(stream.available()).isGreaterThan(body.length / 2);
    }

    @Test
    @DisplayName("배열이 아니면 읽지 않는다")
    void read_notArray_isRejected() {
        for (String value : List.of("1", "\"비밀\"", "{}")) {
            assertThatThrownBy(() -> read("{\"items\": " + value + "}"))
                    .isInstanceOf(JacksonException.class)
                    .hasMessageNotContaining("비밀");
        }
    }

    private static Request read(String json) {
        return MAPPER.readValue(json, Request.class);
    }

    record Request(@MaxItems(3) List<Item> items, @MaxItems(1) List<Integer> numbers) {}

    record Item(String name) {

        Item {
            createdCount++;
        }
    }
}
