# syntax=docker/dockerfile:1
# ---- 1. Build: dependintele se descarca intr-un layer separat (cache cat timp pom.xml nu se schimba) ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests \
 && java -Djarmode=tools -jar target/*.jar extract --layers --destination extracted

# ---- 2. Runtime: doar JRE (Alpine), user fara drepturi de root, layere Spring Boot separate ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
# De la cel mai rar schimbat la cel mai des: o modificare de cod reface doar ultimul layer.
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
USER app
EXPOSE 8080
# Cheia Firebase NU intra in imagine: se monteaza read-only din ./secrets (vezi docker-compose.yml).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "api-gateway.jar"]
