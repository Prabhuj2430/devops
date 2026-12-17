FROM maven:3.9.9-eclipse-temurin-21 AS build

WORKDIR /workspace
ARG SERVICE
ARG APP_VERSION=1.0.0

COPY apps/store-services/ apps/store-services/

RUN case "$SERVICE" in \
      identity|catalog|cart|checkout) ;; \
      *) echo "SERVICE must be one of identity, catalog, cart, checkout" >&2; exit 1 ;; \
    esac \
    && mvn -B -f apps/store-services/pom.xml \
      -pl "$SERVICE" -am -DskipTests package

FROM eclipse-temurin:21-jre-jammy AS runtime

ARG SERVICE
ARG APP_VERSION=1.0.0

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 store \
    && useradd --system --uid 10001 --gid store --home-dir /app store \
    && mkdir -p /app \
    && chown store:store /app

WORKDIR /app
COPY --from=build --chown=10001:10001 \
    /workspace/apps/store-services/${SERVICE}/target/${SERVICE}-1.0.0.jar /app/app.jar

ENV APP_VERSION=${APP_VERSION} \
    PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:InitialRAMPercentage=10 -XX:MaxRAMPercentage=50 -XX:+UseSerialGC"

USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=30s --retries=3 \
    CMD curl --fail --silent http://127.0.0.1:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
