plugins {
    java
    id("java-library")
    id("maven-publish")
//    id("org.springframework.boot") version "3.4.8"
    id("io.spring.dependency-management") version "1.1.7"

}

dependencyManagement {
    imports {
        mavenBom("org.springframework.boot:spring-boot-dependencies:4.2.1")
    }
}

group = "com.msm"
version = "1.0"


java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
    withSourcesJar()
    withJavadocJar()
}

configurations {
    compileOnly {
        extendsFrom(configurations.annotationProcessor.get())
    }
}

repositories {
    mavenCentral{
        metadataSources {
            mavenPom()
            artifact()
        }
        maven { url = uri("https://jitpack.io") }
    }
    mavenCentral()
}
extra["jooq.version"] = "3.21.1"
extra["commons-lang3.version"] = "3.18.0"
val queryDslVersion = "6.10.1"
val awssdkVersion = "2.29.47"

//https://jitpack.io/#lib4jx/commons/3.1
val msmCommonVersion = "e6db7db71b"

dependencies {

    // Spring core
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.2.1"))
    constraints {
        implementation("org.apache.commons:commons-lang3:3.18.0")
    }
    configurations.all {
        exclude(group = "commons-lang", module = "commons-lang")
        resolutionStrategy.eachDependency {
            if (requested.group == "org.apache.commons" && requested.name == "commons-lang3") {
                useVersion("3.18.0")
                because("Fix CVE-2025-48924")
            }
        }
    }

    implementation("org.springframework:spring-context")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    // Spring auto config
    implementation("org.springframework.boot:spring-boot-autoconfigure")

    // nếu có REST API trong lib
    implementation("org.springframework:spring-web")

    // spring security
    implementation("org.springframework.security:spring-security-core")

    implementation("jakarta.servlet:jakarta.servlet-api")

    // validation
    implementation("org.springframework.boot:spring-boot-starter-validation")

    // logging helper
    implementation("org.slf4j:slf4j-api")

    // optional: Lombok
    compileOnly("org.projectlombok:lombok:1.18.30")
    annotationProcessor("org.projectlombok:lombok:1.18.30")

    //spring doc
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.3.0")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // ChangeLogPostgresIT, run only with CHANGELOG_PG_URL set
    testRuntimeOnly("org.postgresql:postgresql")

//    implementation(files("/Users/danhnh/Infomation/Development/Lib/common/build/libs/commons-1.0.0.jar"))
    implementation("com.github.lib4jx:commons:${msmCommonVersion}") { exclude(group = "org.slf4j") }



    // =======================================================================
    // QueryDsl
    // =======================================================================
    implementation("io.github.openfeign.querydsl:querydsl-core:${queryDslVersion}")
    implementation("io.github.openfeign.querydsl:querydsl-jpa:${queryDslVersion}")
    annotationProcessor("io.github.openfeign.querydsl:querydsl-apt:${queryDslVersion}:jpa")
    // Persistence API processor
    annotationProcessor("jakarta.persistence:jakarta.persistence-api")
    // =======================================================================



    // =======================================================================
    // Easy rules
    // =======================================================================
    implementation("org.jeasy:easy-rules-core:4.1.0")
    implementation("org.mvel:mvel2:2.5.2.Final")
    constraints {
        implementation("com.thoughtworks.xstream:xstream:1.4.21") {
            because("Fix RCE of XStream")
        }
        implementation("org.json:json:20240303") {
            because("Fix Denial of Service CVE-2023-5072")
        }
        implementation("org.apache.commons:commons-lang3:3.18.0") {
            because("Fix Uncontrolled Recursion CVE-2025-48924")
        }
    }
    // =======================================================================




    implementation("org.springframework.boot:spring-boot-starter-jooq")
    implementation("org.jooq:jooq:3.21.1")

    implementation("io.github.resilience4j:resilience4j-retry:2.4.0")
    implementation("com.auth0:java-jwt:4.4.0")
    implementation("com.jayway.jsonpath:json-path:3.0.0")
    implementation("org.springframework.boot:spring-boot-starter-cache")
    implementation("com.github.ben-manes.caffeine:caffeine")

    //excel, csv
    implementation("com.github.pjfanning:excel-streaming-reader:5.3.0")
    implementation("org.apache.poi:poi:5.5.0")
    implementation("org.apache.poi:poi-ooxml:5.5.0")
    implementation("org.apache.commons:commons-csv:1.14.1")

    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    // Boot 4 splits these auto-configurations into their own modules: GOM needs RestClient.Builder,
    // AOP for IntegrationLoggingAspect and the Jackson 2 ObjectMapper it injects
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-aspectj")
    implementation("org.springframework.boot:spring-boot-jackson2")
    // Distributed lock (com.msm.core.objects.lock): only for a service that adds spring-integration-redis itself.
    // compileOnly keeps it out of the published pom, so services without it do not get Spring Integration
    // (and Boot's @EnableIntegration) on their classpath.
    compileOnly("org.springframework.integration:spring-integration-redis")
    testImplementation("org.springframework.integration:spring-integration-redis")


    //AWS S3
    implementation("software.amazon.awssdk:s3:${awssdkVersion}")
    implementation("software.amazon.awssdk:sts:${awssdkVersion}")
    implementation("software.amazon.awssdk:sqs:${awssdkVersion}")
}

tasks.jar {
    enabled = true
}

tasks.withType<Test> {
    useJUnitPlatform()
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            groupId = project.group.toString()
            artifactId = "generic-object-management"
            version = project.version.toString()
        }
    }
}