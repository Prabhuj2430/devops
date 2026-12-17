FROM jenkins/inbound-agent:jdk21@sha256:7b2298c381fdecb6b197976079e5b7383b9a80a07830ac5be606e2e1fc9bb990 AS inbound
FROM node:22-bookworm-slim@sha256:bb1bfa8eeb0ecbb463fc52f1b689d147b73f53cc57ab6cf0d22eb27504e27070 AS node
FROM maven:3.9.11-eclipse-temurin-21
USER root
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates git python3 docker.io \
    && rm -rf /var/lib/apt/lists/*
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -sf ../lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm \
    && ln -sf ../lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx
ARG TARGETARCH
RUN curl -fsSLo /usr/local/bin/kubectl "https://dl.k8s.io/release/v1.36.4/bin/linux/${TARGETARCH}/kubectl" \
    && curl -fsSLo /tmp/kubectl.sha256 "https://dl.k8s.io/release/v1.36.4/bin/linux/${TARGETARCH}/kubectl.sha256" \
    && echo "$(cat /tmp/kubectl.sha256)  /usr/local/bin/kubectl" | sha256sum --check \
    && chmod +x /usr/local/bin/kubectl \
    && rm /tmp/kubectl.sha256
COPY --from=inbound /usr/share/jenkins/agent.jar /usr/share/jenkins/agent.jar
WORKDIR /home/jenkins/agent
