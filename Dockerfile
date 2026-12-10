# syntax=docker/dockerfile:1.7.0-labs
FROM ghcr.io/navikt/sif-baseimages/java-chainguard-25:2026.12.04.0755Z

LABEL org.opencontainers.image.source=https://github.com/navikt/k9-los-api

WORKDIR /app
COPY --link target/lib/ /app/lib/
COPY --link target/app.jar /app/app.jar

EXPOSE 8020