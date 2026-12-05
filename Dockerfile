# Multi-stage Dockerfile for CareJourney India (Java 17 + Spring Boot 3.4.5)

FROM maven:3.9.9-eclipse-temurin-17 AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

FROM eclipse-temurin:17-jre-jammy AS runtime
WORKDIR /app

RUN groupadd --system carejourney \
    && useradd --system --gid carejourney --create-home --home-dir /home/carejourney carejourney \
    && mkdir -p /app/uploads \
    && chown -R carejourney:carejourney /app

COPY --from=builder /build/target/carejourney-india-0.1.0.jar /app/app.jar
COPY docker-entrypoint.sh /app/docker-entrypoint.sh
RUN chmod 755 /app/docker-entrypoint.sh && chown carejourney:carejourney /app/docker-entrypoint.sh

USER carejourney
EXPOSE 8080

ENTRYPOINT ["/app/docker-entrypoint.sh"]
