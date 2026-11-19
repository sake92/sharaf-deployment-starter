FROM ghcr.io/graalvm/native-image-community:25-muslib AS build
ADD --checksum=sha256:2bed730595bfa7de20a4632b85d3ab51fc2c0de5e6d9dd17efeaee58491706f4 \
    https://repo.maven.apache.org/maven2/org/scala-sbt/sbt-launch/2.1.0/sbt-launch-2.1.0.jar /opt/sbt-launch.jar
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
