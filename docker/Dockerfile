# CaYu CMS core, built entirely inside Docker — a server needs nothing but Docker (no Java, Gradle or Node).
# Build context = repository root (see docker-compose.yml).
# Ready-made images for amd64 and arm64 (scripts/release.sh): steps 1 and 2 run once on the machine that builds ($BUILDPLATFORM) — their
# result (JavaScript, Java bytecode) is the same for every processor — only step 3 is built per processor.

# 1) admin-gui → core's static resources
FROM --platform=$BUILDPLATFORM node:24-alpine AS admin-gui
WORKDIR /src/services/admin-gui
COPY services/admin-gui/package.json services/admin-gui/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY services/admin-gui/ ./
COPY services/design-system/ /src/services/design-system/
COPY services/contracts/ /src/services/contracts/
RUN npm run build --silent

# 2) core (Quarkus) with the admin-gui, design system and themes
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS core
WORKDIR /src
COPY gradlew settings.gradle build.gradle gradle.properties ./
COPY gradle/ gradle/
COPY buildSrc/ buildSrc/
COPY services/core/ services/core/
COPY services/design-system/ services/design-system/
COPY services/themes/ services/themes/
# the names core and the admin share (lists.json, social.json — read by core at runtime)
COPY services/contracts/ services/contracts/
COPY --from=admin-gui /src/services/core/src/main/resources/META-INF/resources/ services/core/src/main/resources/META-INF/resources/
# the version of a release (scripts/release.sh 0.1.0) — empty between two versions: Gradle then takes its own (…-SNAPSHOT)
ARG CAYU_VERSION=
RUN --mount=type=cache,target=/root/.gradle ./gradlew :services:core:build -x test -q --no-daemon ${CAYU_VERSION:+-PcayuVersion=$CAYU_VERSION}

# 3) runtime: JRE + libwebp (WebP versions of uploaded images, see WebpEncoder)
FROM eclipse-temurin:25-jre

# marks the image, so scripts/docker.sh can remove its own old versions after a build (and nothing else)
LABEL org.opencontainers.image.title="cayu-core"

# libwebp7: WebP versions of photos (WebpEncoder); curl: the health check of Docker (docker-compose.yml)
RUN apt-get update && apt-get install -y --no-install-recommends libwebp7 curl && rm -rf /var/lib/apt/lists/*

WORKDIR /deployments
COPY --from=core /src/services/core/build/quarkus-app/lib/ lib/
COPY --from=core /src/services/core/build/quarkus-app/*.jar ./
COPY --from=core /src/services/core/build/quarkus-app/app/ app/
COPY --from=core /src/services/core/build/quarkus-app/quarkus/ quarkus/

RUN mkdir -p /srv/site /srv/media /srv/state && chown -R 1001:1001 /srv/site /srv/media /srv/state

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Djava.awt.headless=true -Djava.util.logging.manager=org.jboss.logmanager.LogManager"
ENV CAYU_SITE_DIR=/srv/site
ENV CAYU_MEDIA_DIR=/srv/media
ENV CAYU_STATE_DIR=/srv/state

EXPOSE 8090
USER 1001
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar quarkus-run.jar"]

# the commit the image was built from (scripts/docker.sh sets it): an update broken off between git merge and the build leaves the
# code new and the image old — scripts/docker.sh update sees it by this and builds. Last, so a new commit only changes this layer.
ARG CAYU_REVISION=unknown
LABEL org.opencontainers.image.revision="${CAYU_REVISION}"
