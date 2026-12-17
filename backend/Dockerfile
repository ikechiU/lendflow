# syntax=docker/dockerfile:1

# ---- Build: compile the Boot jar and split it into layers ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Dependencies first, so they stay cached until build files change.
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
# Retried: one failed download from Maven Central or the plugin portal should not fail a deploy.
RUN --mount=type=cache,target=/root/.gradle \
    for wait in 10 30 0; do \
      ./gradlew --no-daemon -q dependencies > /dev/null && exit 0; \
      echo "Could not download the dependencies" >&2; sleep $wait; \
    done; exit 1

COPY src src
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon -q bootJar \
 && java -Djarmode=tools -jar build/libs/*.jar extract --layers --launcher --destination extracted

# ---- Runtime: JRE only, non-root ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S lendflow && adduser -S -G lendflow lendflow \
 && mkdir -p /app/uploads /app/config && chown lendflow:lendflow /app/uploads

# Least to most frequently changed, so code changes reuse the lower layers.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER lendflow
EXPOSE 8080

ENV JAVA_TOOL_OPTIONS="-Xmx256m -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError" \
    SPRING_PROFILES_ACTIVE=prod

HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/api/health | grep -q '"UP"' || exit 1

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
