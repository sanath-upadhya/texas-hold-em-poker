# syntax=docker/dockerfile:1

# ---- Build stage: full JDK + Maven wrapper ----------------------------------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Download dependencies first so this layer is cached until a pom.xml changes.
# backend/pom.xml is the parent; the game is the app module (more modules get their own folder).
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY holdem-engine/pom.xml holdem-engine/
COPY web-basics-starter/pom.xml web-basics-starter/
COPY user-directory/pom.xml user-directory/
COPY module-migrations-starter/pom.xml module-migrations-starter/
COPY friends-starter/pom.xml friends-starter/
COPY auth-starter/pom.xml auth-starter/
COPY chat-starter/pom.xml chat-starter/
COPY app/pom.xml app/
RUN ./mvnw --batch-mode --quiet dependency:go-offline

COPY holdem-engine/src holdem-engine/src
COPY web-basics-starter/src web-basics-starter/src
COPY user-directory/src user-directory/src
COPY module-migrations-starter/src module-migrations-starter/src
COPY friends-starter/src friends-starter/src
COPY auth-starter/src auth-starter/src
COPY chat-starter/src chat-starter/src
COPY app/src app/src
RUN ./mvnw --batch-mode --quiet package -DskipTests \
    && cp app/target/holdem-*.jar /workspace/app.jar

# ---- Runtime stage: JRE only, non-root --------------------------------------
FROM eclipse-temurin:21-jre
RUN groupadd --system --gid 10001 holdem \
    && useradd --system --uid 10001 --gid holdem --no-create-home holdem \
    && mkdir -p /var/log/holdem /var/lib/holdem/bot-models \
    && chown holdem:holdem /var/log/holdem /var/lib/holdem/bot-models
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER holdem

EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=5 \
    CMD curl -fsS http://localhost:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
