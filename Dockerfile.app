FROM debian:bookworm-slim AS build
ARG TARGETARCH
ARG SCALA_CLI_VERSION=1.16.0
RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates curl openjdk-17-jdk-headless clang libgc-dev libunwind-dev zlib1g-dev libssl-dev \
    && rm -rf /var/lib/apt/lists/*
RUN case "$TARGETARCH" in amd64) arch=x86_64 ;; arm64) arch=aarch64 ;; *) exit 1 ;; esac \
    && curl -fsSL "https://github.com/VirtusLab/scala-cli/releases/download/v${SCALA_CLI_VERSION}/scala-cli-${arch}-pc-linux.gz" | gzip -d > /usr/local/bin/scala \
    && chmod +x /usr/local/bin/scala
WORKDIR /app
COPY Main.scala .
RUN scala --power package Main.scala --server=false --native --native-mode release-fast \
    --native-multithreading -o /app/server

FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends libgc1 libunwind8 zlib1g libssl3 \
    && rm -rf /var/lib/apt/lists/*
COPY --from=build /app/server /app/server
USER 65534:65534
ENTRYPOINT ["/app/server"]
