# Production hardened non-root runtime image for Rasteh backend (Phase 14)
# Override BASE_IMAGE via --build-arg if a private/regional registry mirror is required.
ARG BASE_IMAGE=docker.iranserver.com/eclipse-temurin:17-jre-alpine
FROM ${BASE_IMAGE}

# Create dedicated non-root runtime user and group
RUN addgroup -S rasteh && adduser -S rasteh -G rasteh

WORKDIR /app

# Copy single executable bootJar (plain jar excluded via .dockerignore)
ARG JAR_FILE=build/libs/Rasteh-0.0.1-SNAPSHOT.jar
COPY --chown=rasteh:rasteh ${JAR_FILE} /app/app.jar

USER rasteh:rasteh

EXPOSE 8080

ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
