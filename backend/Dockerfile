# syntax=docker/dockerfile:1.7

FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /app

# Copy build scripts and metadata first for better layer caching
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle

# Ensure gradlew is executable
RUN chmod +x gradlew

# Resolve dependencies before source copy to improve cache hit rate
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon dependencies

COPY src ./src

# Build the bootable jar, extract layers, and discard fat archive in runtime stage
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar \
    && JAR_PATH="$(find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' | head -n 1)" \
    && test -n "$JAR_PATH" \
    && cp "$JAR_PATH" build/libs/app.jar \
    && java -Djarmode=tools -jar build/libs/app.jar extract --layers --destination build/extracted

FROM eclipse-temurin:25-jre AS runner
WORKDIR /app

# Copy layered application components (dependencies layer remains cached across source changes)
COPY --from=build /app/build/extracted/dependencies/ ./
COPY --from=build /app/build/extracted/spring-boot-loader/ ./
COPY --from=build /app/build/extracted/snapshot-dependencies/ ./
COPY --from=build /app/build/extracted/application/ ./

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
