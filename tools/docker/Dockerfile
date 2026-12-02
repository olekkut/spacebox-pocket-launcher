# The build tools for tools/docker-gradle.sh, installed once instead of on every build:
#   docker build -t sbpocket-build tools/docker
FROM debian:trixie
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update -qq \
    && apt-get install -y -qq --no-install-recommends openjdk-21-jdk-headless unzip curl ca-certificates git patch \
        python3 file make bison gcc libc6-dev xz-utils rsync \
    && rm -rf /var/lib/apt/lists/*
