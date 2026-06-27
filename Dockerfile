# =============================================================================
# Stage 1: Build
# Uses a Maven builder image. Dependencies are cached in a separate layer so
# re-builds only recompile changed sources, not re-download the internet.
# =============================================================================
FROM eclipse-temurin:21-jdk-alpine AS builder

WORKDIR /build

# Download dependencies first — this layer is cached as long as pom.xml is unchanged
COPY pom.xml .
RUN mvn -f pom.xml dependency:go-offline -B --no-transfer-progress 2>/dev/null || \
    (apk add --no-cache maven && mvn -f pom.xml dependency:go-offline -B --no-transfer-progress)

# Install Maven (Alpine doesn't include it in the base JDK image)
RUN apk add --no-cache maven

# Copy source and build (skip tests — they run in CI, not in image build)
COPY src ./src
RUN mvn -f pom.xml package -DskipTests -B --no-transfer-progress

# =============================================================================
# Stage 2: Runtime
# Minimal JRE image — no build tools, no shell scripts, smaller attack surface.
# =============================================================================
FROM eclipse-temurin:21-jre-alpine AS runtime

# Security: run as non-root
RUN addgroup -S memfs && adduser -S memfs -G memfs
USER memfs

WORKDIR /app

# Copy only the fat jar — nothing else from the build stage leaks
COPY --from=builder /build/target/memfs-*.jar app.jar

# Expose application port
EXPOSE 8080

# JVM tuning:
#   -XX:+UseContainerSupport            → respect cgroup CPU/memory limits
#   -XX:MaxRAMPercentage=75.0           → use up to 75% of container RAM for heap
#   -XX:+OptimizeStringConcat           → Java 21 string optimisation
#   -Djava.security.egd=...             → faster SecureRandom on Linux (no /dev/random block)
ENTRYPOINT ["java", \
    "-XX:+UseContainerSupport", \
    "-XX:MaxRAMPercentage=75.0", \
    "-XX:+OptimizeStringConcat", \
    "-Djava.security.egd=file:/dev/./urandom", \
    "-jar", "app.jar"]
