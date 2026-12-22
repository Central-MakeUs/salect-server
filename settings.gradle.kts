plugins {
	// 로컬에 Java 21이 없어도 toolchain을 자동으로 내려받는다
	id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "salect"
