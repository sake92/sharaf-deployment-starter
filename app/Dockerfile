FROM eclipse-temurin:21-jdk-jammy AS build
ARG SBT_VERSION=2.0.12
RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates curl clang libgc-dev libunwind-dev zlib1g-dev libssl-dev \
    && rm -rf /var/lib/apt/lists/*
RUN curl -fsSL "https://repo.maven.apache.org/maven2/org/scala-sbt/sbt-launch/${SBT_VERSION}/sbt-launch-${SBT_VERSION}.jar" -o /opt/sbt-launch.jar \
    && printf '#!/bin/sh\nexec java -jar /opt/sbt-launch.jar "$@"\n' > /usr/local/bin/sbt \
    && chmod +x /usr/local/bin/sbt
WORKDIR /app
COPY build.sbt .
COPY project project
COPY src src
COPY resources resources
RUN sbt nativeLink

FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends libgc1 libunwind8 zlib1g libssl3 \
    && rm -rf /var/lib/apt/lists/*
COPY --from=build /app/target/native/server /app/server
USER 65534:65534
ENTRYPOINT ["/app/server"]
