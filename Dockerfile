# Pinned by digest so the base image only changes deliberately; bump it together with the tag.
FROM eclipse-temurin:21-jre-alpine-3.24@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70

# Fixed ids: the data volumes are owned by 100:101, so these must not change between builds.
RUN addgroup -S -g 101 noba && adduser -S -u 100 -G noba noba

# Pick up Alpine security fixes published after the base image was built.
RUN apk upgrade --no-cache

WORKDIR /app

COPY modules/noba-app/target/noba-backend.jar app.jar

RUN chown noba:noba app.jar

USER noba

EXPOSE 8080

ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
