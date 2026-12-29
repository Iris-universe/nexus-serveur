FROM debian:bookworm-slim
RUN dpkg --add-architecture i386 && apt-get update && apt-get install -y --no-install-recommends lib32gcc-s1 lib32stdc++6 ca-certificates curl libgdiplus libsqlite3-0 procps python3 unzip && rm -rf /var/lib/apt/lists/*
