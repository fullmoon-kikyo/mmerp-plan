FROM eclipse-temurin:25.0.5_8-jre-noble@sha256:e3b6f7887a50f20d8f07abf279d8a81a5953fb398a9555bd9edd56b9bd15968c

WORKDIR /app
COPY --chown=10001:10001 application.jar /app/application.jar
COPY --chown=10001:10001 HttpProbe.class /app/HttpProbe.class

USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=3 CMD ["java", "-cp", "/app", "HttpProbe", "http://127.0.0.1:8080/actuator/health", "200"]
ENTRYPOINT ["java", "-jar", "/app/application.jar", "--debug=false"]
