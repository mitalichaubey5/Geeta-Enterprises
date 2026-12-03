# syntax=docker/dockerfile:1

# Build stage: Java 17 + Maven wrapper. Tests run during image build.
FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /workspace

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl unzip \
    && rm -rf /var/lib/apt/lists/*

COPY .mvn ./.mvn
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw

COPY src ./src
RUN ./mvnw -B -ntp verify

# Runtime stage: JRE only, non-root, no service-account JSON.
FROM eclipse-temurin:17-jre-jammy AS runtime
WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY --from=build /workspace/target/enterprises-api-1.0.0.jar /app/app.jar

RUN useradd --system --uid 10001 --create-home --shell /usr/sbin/nologin appuser \
    && chown -R appuser:appuser /app

ENV PORT=8080 \
    FIREBASE_ADMIN_ENABLED=true \
    FIREBASE_PROJECT_ID=geeta-enterprises-db551 \
    APP_TIMEZONE=Asia/Kolkata

USER appuser
EXPOSE 8080

ENTRYPOINT [
    "java",
    "-Djava.security.egd=file:/dev/./urandom",
    "-XX:MaxRAMPercentage=60.0",
    "-jar",
    "/app/app.jar"
]
