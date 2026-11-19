FROM ghcr.io/graalvm/native-image-community:25-muslib AS build
ADD --checksum=sha256:d173ae4bd6eb07fd70b000a12cb7275c7aab26c657e3c9932f497d9578d71eb1 \
    https://repo.maven.apache.org/maven2/org/scala-sbt/sbt-launch/2.0.12/sbt-launch-2.0.12.jar /opt/sbt-launch.jar
WORKDIR /app
COPY build.sbt .
COPY project project
COPY src src
COPY resources resources
RUN java -jar /opt/sbt-launch.jar 'set nativeImageOptions ++= Seq("--static", "--libc=musl")' nativeImage

FROM alpine:3.24
COPY --from=build /app/target/out/jvm/scala-3.9.0/server/native-image/server /app/server
USER 65534:65534
ENTRYPOINT ["/app/server"]
