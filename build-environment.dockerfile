
# Docker image for building the server.

# Build the image using:
# docker build --platform linux/amd64 -f build-environment.dockerfile -t amqhi/server-build:1.0 .

# Use Eclipse Temurin JDK 25
FROM eclipse-temurin:25-jdk

# Install required build utilities
RUN apt-get update && \
    apt-get install -y --no-install-recommends \
        ca-certificates \
        python3 \
        python3-pip \
        git \
        openssh-client && \
    rm -rf /var/lib/apt/lists/*

# Set the working directory
WORKDIR /workspace
