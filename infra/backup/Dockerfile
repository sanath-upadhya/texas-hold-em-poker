# syntax=docker/dockerfile:1
# Nightly database backups (see backup.sh). Built on the same Postgres image as the database, so
# pg_dump matches the server's major version, plus rclone (copies off the machine) and age
# (encryption), both static binaries, and curl (pings Healthchecks.io after each backup).
FROM rclone/rclone:1.76.0 AS rclone

FROM postgres:16
ARG TARGETARCH
COPY --from=rclone /usr/local/bin/rclone /usr/local/bin/rclone
# rclone needs root certificates for HTTPS destinations (S3); the Postgres image has none.
COPY --from=rclone /etc/ssl/certs/ca-certificates.crt /etc/ssl/certs/ca-certificates.crt
ADD --checksum=sha256:63d2f666efd5456eff86c956449ecb322f2b6eb6c5a5af4714ebb318650867cd \
    https://github.com/FiloSottile/age/releases/download/v1.4.0/age-v1.4.0-linux-amd64.tar.gz /tmp/age-amd64.tgz
ADD --checksum=sha256:2d6f8a8c3eb30f365103993601a71fce71e57eeccf6a4c43c42192f899eab436 \
    https://github.com/FiloSottile/age/releases/download/v1.4.0/age-v1.4.0-linux-arm64.tar.gz /tmp/age-arm64.tgz
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
RUN tar xzf "/tmp/age-${TARGETARCH:-amd64}.tgz" -C /usr/local/bin --strip-components=1 age/age age/age-keygen \
    && rm /tmp/age-*.tgz \
    && mkdir -p /backups
COPY --chmod=755 backup.sh backup-loop.sh healthcheck.sh /usr/local/bin/
HEALTHCHECK --interval=5m --timeout=10s --start-period=30s --retries=1 CMD ["healthcheck.sh"]
ENTRYPOINT ["backup-loop.sh"]
