# syntax=docker/dockerfile:1

FROM --platform=$BUILDPLATFORM golang:1.25-alpine AS builder

ARG TARGETOS
ARG TARGETARCH

WORKDIR /src

COPY go.mod go.sum ./
RUN go mod download

COPY . .

RUN CGO_ENABLED=0 GOOS=$TARGETOS GOARCH=$TARGETARCH \
    go build -trimpath -ldflags="-s -w" -o /out/auris-server ./cmd/auris-server

FROM alpine:3.21

LABEL org.opencontainers.image.source="https://github.com/thalisonnunes20/auris"

RUN apk add --no-cache ca-certificates tzdata yt-dlp ffmpeg && \
    mkdir -p /data/db /data/library /data/media/spotify /data/media/youtube /data/media/uploads /data/media/covers

COPY --from=builder /out/auris-server /usr/local/bin/auris-server

ENV AURIS_DATA_DIR=/data \
    AURIS_LIBRARY_DIR=/data/library \
    AURIS_PORT=8787 \
    AURIS_WEB_PORT=8788 \
    AURIS_ALLOW_REGISTRATION=true

EXPOSE 8787 8788

HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
    CMD ["/usr/local/bin/auris-server", "-healthcheck"]

ENTRYPOINT ["/usr/local/bin/auris-server"]
