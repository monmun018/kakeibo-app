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

# Build the bootable jar and normalize output name for the runtime stage
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar \
    && JAR_PATH="$(find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' | head -n 1)" \
    && test -n "$JAR_PATH" \
    && cp "$JAR_PATH" build/libs/app.jar

FROM eclipse-temurin:25-jre AS runner
WORKDIR /app

# Copy the built jar
COPY --from=build /app/build/libs/app.jar /app/app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
