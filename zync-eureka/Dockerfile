# ── Stage 1: Build ─────────────────────────────────────────────────────────
FROM maven:3.9.11-eclipse-temurin-25 AS builder
WORKDIR /workspace

# All module POMs — cached layer; only invalidates when a pom.xml changes
COPY pom.xml                               pom.xml
COPY zync-proto/pom.xml                    zync-proto/pom.xml
COPY zync-common/pom.xml                   zync-common/pom.xml
COPY zync-eureka/pom.xml                   zync-eureka/pom.xml
COPY zync-gateway/pom.xml                  zync-gateway/pom.xml
COPY authservice/pom.xml                   authservice/pom.xml
COPY userservice/pom.xml                   userservice/pom.xml
COPY chatservice/pom.xml                   chatservice/pom.xml
COPY movieservice/pom.xml                  movieservice/pom.xml
COPY streamingservice/pom.xml              streamingservice/pom.xml
COPY watchpartyservice/pom.xml             watchpartyservice/pom.xml
COPY notificationandcacheservice/pom.xml   notificationandcacheservice/pom.xml
COPY zync-e2e-tests/pom.xml                zync-e2e-tests/pom.xml

# Shared module sources — cached unless zync-proto or zync-common changes
COPY zync-proto/src   zync-proto/src
COPY zync-common/src  zync-common/src
RUN mvn -N install -DskipTests -q \
    && mvn -pl zync-proto,zync-common install -DskipTests -q

# Eureka source + build
COPY zync-eureka/src  zync-eureka/src
RUN mvn -pl zync-eureka package -DskipTests -q

# ── Stage 2: Runtime ────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=builder /workspace/zync-eureka/target/zync-eureka-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8761
ENTRYPOINT ["java", "-jar", "app.jar"]