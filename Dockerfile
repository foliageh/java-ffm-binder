FROM amazoncorretto:25

RUN dnf install -y -q clang findutils && dnf clean all

WORKDIR /app

# Cache Gradle distribution and project dependencies in a separate layer
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
RUN chmod +x ./gradlew && ./gradlew --no-daemon dependencies --quiet

COPY src ./src

CMD ["./gradlew", "--no-daemon", "check", "run"]
