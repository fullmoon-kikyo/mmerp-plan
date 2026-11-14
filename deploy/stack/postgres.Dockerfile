FROM postgres:18.6@sha256:e3d24f6906d0760bf4da0dae872415391ededefad23fd471c47dc53b0ddf3c42

# Debian trixie-security, authenticated index recorded in round-7 evidence.
# BuildKit fetches and verifies the fixed package; vulnerable APT is never used.
ADD --checksum=sha256:8c27c342230503b73dfde629642c3b352e87b554e06d60cf58772f236a305ceb https://security.debian.org/debian-security/pool/updates/main/z/zlib/zlib1g_1.3.dfsg+really1.3.1-1+deb13u1_amd64.deb /tmp/zlib1g.deb
RUN --network=none dpkg -i /tmp/zlib1g.deb \
    && test "$(dpkg-query -W -f='${Version}' zlib1g)" = '1:1.3.dfsg+really1.3.1-1+deb13u1' \
    && rm /tmp/zlib1g.deb
