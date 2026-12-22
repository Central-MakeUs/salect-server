plugins {
	java
	checkstyle
	id("org.springframework.boot") version "4.2.1"
	id("io.spring.dependency-management") version "1.1.7"
	id("com.diffplug.spotless") version "8.9.0"
}

group = "com.salect"
version = "0.0.1-SNAPSHOT"
description = "SALECT backend"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

repositories {
	mavenCentral()
}

// Spring Boot BOM이 관리하지 않는 라이브러리 버전
val springdocVersion = "3.2.1"
val cloudSqlSocketFactoryVersion = "1.31.2"

dependencies {
	// Web
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.springframework.boot:spring-boot-starter-validation")

	// Security
	implementation("org.springframework.boot:spring-boot-starter-security")
	// JWT 발급·검증 (우리 Access Token, 카카오 ID 토큰)
	implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")

	// Database
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.flywaydb:flyway-database-postgresql")
	runtimeOnly("org.postgresql:postgresql")
	// 운영(Cloud Run)에서 Cloud SQL에 IP 노출 없이 소켓으로 붙는다
	runtimeOnly("com.google.cloud.sql:postgres-socket-factory:$cloudSqlSocketFactoryVersion")

	// API 문서 (Swagger)
	implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:$springdocVersion")

	// 운영 (헬스 체크)
	implementation("org.springframework.boot:spring-boot-starter-actuator")

	// Lombok
	compileOnly("org.projectlombok:lombok")
	annotationProcessor("org.projectlombok:lombok")
	testCompileOnly("org.projectlombok:lombok")
	testAnnotationProcessor("org.projectlombok:lombok")

	// Test — 슬라이스 테스트
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-test")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	// Test — Testcontainers (실제 PostgreSQL)
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
}

tasks.withType<Test> {
	useJUnitPlatform()
}

// 배포 이미지(Dockerfile)가 찾기 쉽게 실행 jar 이름을 고정하고, 쓰지 않는 plain jar는 만들지 않는다
tasks.bootJar {
	archiveFileName = "app.jar"
}
tasks.jar {
	enabled = false
}

// 포맷: google-java-format AOSP 스타일(4칸 들여쓰기). pre-commit 훅이 커밋 전에 자동 적용한다.
spotless {
	java {
		target("src/**/*.java")
		googleJavaFormat().aosp()
		removeUnusedImports()
	}
}

// 규칙 검사: 포맷은 Spotless가 맡으므로 네이밍·임포트·기본 품질 규칙만 본다.
checkstyle {
	toolVersion = "14.5.0"
	configFile = file("config/checkstyle/checkstyle.xml")
}

// 클론 후 첫 빌드 때 .githooks를 git 훅 경로로 등록한다. 수동으로 하려면: git config core.hooksPath .githooks
val gitDir = layout.projectDirectory.dir(".git").asFile
val installGitHooks by tasks.registering(Exec::class) {
	description = ".githooks를 git 훅 경로로 등록한다."
	onlyIf { gitDir.exists() }
	commandLine("git", "config", "core.hooksPath", ".githooks")
}
tasks.named("compileJava") {
	dependsOn(installGitHooks)
}
