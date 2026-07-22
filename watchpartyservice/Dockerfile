# ── Stage 1: Build ─────────────────────────────────────────────────────────
FROM maven:3.9.11-eclipse-temurin-25 AS builder
WORKDIR /workspace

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

COPY zync-proto/src   zync-proto/src
COPY zync-common/src  zync-common/src
RUN mvn -N install -DskipTests -q \
    && mvn -pl zync-proto,zync-common install -DskipTests -q

COPY watchpartyservice/src  watchpartyservice/src
RUN mvn -f watchpartyservice/pom.xml package -DskipTests -q

# ── Stage 2: Runtime ────────────────────────────────────────────────────────
# Astra DB bundle is volume-mounted at runtime — NOT baked into this image.
# Mount: -v ./infra/astra:/app/astra:ro
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=builder /workspace/watchpartyservice/target/watchpartyservice-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8085 9085
ENTRYPOINT ["java", "-jar", "app.jar"]