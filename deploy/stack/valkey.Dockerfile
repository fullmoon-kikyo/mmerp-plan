FROM valkey/valkey:8.1.11@sha256:8f836008e0986c36adf50da714c7060cf689dbb335f61fe077939d90fa650809

# Exact Debian trixie-security packages. No apt-get update/install or HTTP retry.
ADD --checksum=sha256:15c2030e0fb46580af4f1b4cc303f4bd26da781b004e99763bc9eff7cf8e19b8 https://security.debian.org/debian-security/pool/updates/main/a/apt/apt_3.0.4_amd64.deb /tmp/apt.deb
ADD --checksum=sha256:577eb8f489de419290102364892dbd13ca256297b61f96d61b114fd4ac18be41 https://security.debian.org/debian-security/pool/updates/main/a/apt/libapt-pkg7.0_3.0.4_amd64.deb /tmp/libapt.deb
ADD --checksum=sha256:8c27c342230503b73dfde629642c3b352e87b554e06d60cf58772f236a305ceb https://security.debian.org/debian-security/pool/updates/main/z/zlib/zlib1g_1.3.dfsg+really1.3.1-1+deb13u1_amd64.deb /tmp/zlib1g.deb
RUN --network=none dpkg -i /tmp/apt.deb /tmp/libapt.deb /tmp/zlib1g.deb \
    && test "$(dpkg-query -W -f='${Version}' apt)" = '3.0.4' \
    && test "$(dpkg-query -W -f='${Version}' libapt-pkg7.0)" = '3.0.4' \
    && test "$(dpkg-query -W -f='${Version}' zlib1g)" = '1:1.3.dfsg+really1.3.1-1+deb13u1' \
    && rm /tmp/apt.deb /tmp/libapt.deb /tmp/zlib1g.deb
