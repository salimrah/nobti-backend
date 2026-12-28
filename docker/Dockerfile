# Pinned by digest so the base image only changes deliberately; bump it together with the tag.
FROM eclipse-temurin:21-jre-alpine-3.24@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70 AS base

FROM base AS layers
WORKDIR /build
COPY modules/server-app/build/libs/nobti-backend.jar nobti-backend.jar
RUN java -Djarmode=tools -jar nobti-backend.jar extract --layers --destination out

FROM base

# Fixed ids: the data volumes are owned by 100:101, so these must not change between builds.
RUN addgroup -S -g 101 noba && adduser -S -u 100 -G noba noba

# Pick up Alpine security fixes published after the base image was built.
RUN apk upgrade --no-cache

# A new, empty volume takes over the owner of the directory it is mounted on.
RUN mkdir -p /app/data/media /var/lib/noba && chown -R noba:noba /app/data /var/lib/noba

WORKDIR /app

# From rarely to often changed: most releases only replace the last, small layer.
COPY --from=layers /build/out/dependencies/ ./
COPY --from=layers /build/out/spring-boot-loader/ ./
COPY --from=layers /build/out/snapshot-dependencies/ ./
COPY --from=layers /build/out/application/ ./

USER noba

EXPOSE 8080

# The heap is a share of the container's memory limit; the rest is for threads, classes and buffers.
# G1 is named because Java picks a collector with long pauses in small containers.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=55.0 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar nobti-backend.jar"]
