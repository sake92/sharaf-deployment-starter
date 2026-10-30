FROM eclipse-temurin:21-jdk-jammy AS build
ARG DEDER_VERSION=early-access
RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates curl clang libgc-dev libunwind-dev zlib1g-dev libssl-dev \
    && rm -rf /var/lib/apt/lists/*
RUN curl -fsSL "https://github.com/sake92/deder/releases/download/${DEDER_VERSION}/deder-client.jar" -o /opt/deder-client.jar \
    && printf '#!/bin/sh\nexec java -jar /opt/deder-client.jar "$@"\n' > /usr/local/bin/deder \
    && chmod +x /usr/local/bin/deder
WORKDIR /app
COPY deder.pkl .
COPY src src
COPY resources resources
RUN deder exec -t nativeLink -m app || { tail -n 100 .deder/logs/server.log; exit 1; }

FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends libgc1 libunwind8 zlib1g libssl3 \
    && rm -rf /var/lib/apt/lists/*
COPY --from=build /app/.deder/out/app/nativeLink/app /app/server
USER 65534:65534
ENTRYPOINT ["/app/server"]
