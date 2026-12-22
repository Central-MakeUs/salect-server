# 운영 이미지. 테스트는 CI에서 이미 돌리므로 여기서는 실행 jar만 만든다.

# ---- build ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# 의존성 레이어를 먼저 받아 두면 소스만 바뀐 빌드는 캐시를 재사용한다
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null

COPY config config
COPY src src
# CDS는 중첩 jar가 아닌 "app.jar + lib/" 형태여야 해서 --launcher 없이 푼다
RUN ./gradlew --no-daemon bootJar \
    && java -Djarmode=tools -jar build/libs/app.jar extract --layers --destination extracted

# ---- run ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S -G app -u 10001 app

# 자주 바뀌지 않는 레이어부터 복사한다 (의존성 → 로더 → 애플리케이션)
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

# CDS 학습 실행: 컨텍스트가 뜨는 데까지 한 번 돌려 로딩한 클래스를 app.jsa에 저장한다.
# JWT_SECRET은 이 실행에만 쓰는 가짜 값이다. ENV로 두면 이미지에 남아 운영에서 키 없이도 서버가 뜨므로 -D로만 넘긴다.
# 빌드 중에는 DB가 없으므로 DB에 접속하는 단계(Flyway, 스키마 검증, JDBC 메타데이터 조회)만 끈다.
RUN java -XX:ArchiveClassesAtExit=app.jsa \
        -Dspring.context.exit=onRefresh \
        -Dspring.profiles.active=prod \
        -DDB_URL=jdbc:postgresql://localhost:5432/cds-training \
        -DDB_USERNAME=cds -DDB_PASSWORD=cds \
        -DJWT_SECRET=cds-training-only-not-a-real-secret \
        -Dspring.flyway.enabled=false \
        -Dspring.jpa.hibernate.ddl-auto=none \
        -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
        -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
        -jar app.jar \
    && chown app:app app.jsa

USER app
# 컨테이너 메모리 한도에 맞춰 힙 크기를 잡고, 학습해 둔 CDS 아카이브로 클래스 로딩을 건너뛴다
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:SharedArchiveFile=app.jsa", "-jar", "app.jar"]
