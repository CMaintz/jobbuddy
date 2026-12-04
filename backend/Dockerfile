FROM eclipse-temurin:21.0.13_9-jdk-alpine@sha256:82801f9dcdcbad5a05082aba8c86d1da5b72ccb498e71318b1f91b5a477887b3 AS build
WORKDIR /app
COPY gradlew gradlew.bat settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
COPY backend ./backend
RUN chmod +x gradlew && ./gradlew :backend:bootJar --no-daemon -q

# The document renderer shells out to Typst. Pinned and checksum-verified; keep the version
# equal to backend/mise.toml (and desktop/scripts/fetch-typst.mjs) so the image compiles
# templates exactly like local dev, CI and the desktop app.
FROM eclipse-temurin:21.0.13_9-jre-alpine@sha256:ac05c3c42b7c2f1a52c9bd52f01041fa1958231b15ebeae7420429cbc5baf474 AS typst
ARG TYPST_VERSION=0.15.1
ARG TYPST_SHA256=a6d077d0a95eed5a2eba715b2dae06be954f624ccbf85758a03f389ded33118c
WORKDIR /tmp/typst
RUN apk add --no-cache curl xz \
    && curl -fsSLo typst.tar.xz \
        "https://github.com/typst/typst/releases/download/v${TYPST_VERSION}/typst-x86_64-unknown-linux-musl.tar.xz" \
    && echo "${TYPST_SHA256}  typst.tar.xz" | sha256sum -c - \
    && tar -xJf typst.tar.xz --strip-components=1 \
    && ./typst --version

FROM eclipse-temurin:21.0.13_9-jre-alpine@sha256:ac05c3c42b7c2f1a52c9bd52f01041fa1958231b15ebeae7420429cbc5baf474
WORKDIR /app
# The backend writes uploads and its installed Typst fonts under app.data-dir, which is /app here.
RUN addgroup -S spring && adduser -S spring -G spring && chown spring:spring /app
COPY --from=build /app/backend/build/libs/*.jar app.jar
COPY --from=typst /tmp/typst/typst /usr/local/bin/typst
USER spring
EXPOSE 8080
# Busybox wget ships with the Alpine base; /actuator/health is public (SecurityConfig).
HEALTHCHECK --interval=15s --timeout=10s --start-period=60s --retries=5 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
