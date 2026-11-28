# syntax=docker/dockerfile:1

# --- build stage: Maven wrapper + JDK -------------------------------------------------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Dependencies first, so source edits don't invalidate the dependency layer.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline

COPY src/ src/
# Tests run outside the image build (`./mvnw verify`): integration tests need Docker
# (Testcontainers), which isn't available inside `docker build`.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests \
    && cp target/*.jar app.jar

# --- runtime stage: JRE only -----------------------------------------------------------
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system app && useradd --system --gid app app
COPY --from=build /app/app.jar app.jar
USER app
EXPOSE 8081
# Size the heap from the container's memory limit instead of the host's.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
