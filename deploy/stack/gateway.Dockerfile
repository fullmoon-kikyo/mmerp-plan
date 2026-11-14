FROM ghcr.io/nginx/nginx-unprivileged:1.30.6-alpine3.24@sha256:6b0610b60dff09248d642643a29393543a92eb355b00bbd1d12c7af562ef94c4

COPY nginx.conf /etc/nginx/nginx.conf
COPY html/ /usr/share/nginx/html/
COPY frontend.LICENSE /usr/share/doc/mmerp/frontend.LICENSE

USER 101:101
EXPOSE 8080 8443
STOPSIGNAL SIGQUIT
HEALTHCHECK --interval=5s --timeout=3s --start-period=10s --retries=3 \
    CMD wget -q -T 2 -O /dev/null http://127.0.0.1:8080/healthz || exit 1

# The unprivileged configuration writes only into /tmp, including the PID.
ENTRYPOINT ["nginx", "-g", "daemon off;"]
