FROM maven:3-eclipse-temurin-27 AS toolchain
RUN apt-get update && apt-get install -y --no-install-recommends capnproto libcapnp-dev && rm -rf /var/lib/apt/lists/*

FROM toolchain AS build
WORKDIR /build
COPY pom.xml .
COPY socialbox-common/pom.xml socialbox-common/
COPY socialbox-client/pom.xml socialbox-client/
COPY socialbox-server/pom.xml socialbox-server/
COPY socialbox-test-plugin/pom.xml socialbox-test-plugin/
RUN mvn -B -q -pl socialbox-server -am dependency:go-offline
COPY socialbox-common/src socialbox-common/src
COPY socialbox-client/src socialbox-client/src
COPY socialbox-server/src socialbox-server/src
RUN mvn -B -q -pl socialbox-server -am -DskipTests package

FROM eclipse-temurin:27-jre
RUN apt-get update && apt-get install -y --no-install-recommends libjxl-tools && rm -rf /var/lib/apt/lists/*
RUN useradd --system --home /var/lib/socialbox socialbox && mkdir -p /var/lib/socialbox /etc/socialbox && chown socialbox /var/lib/socialbox
COPY --from=build /build/socialbox-server/target/socialbox-server.jar /opt/socialbox/socialbox-server.jar
ENV SB_LOG_LEVEL=INFO
USER socialbox
EXPOSE 80 443 443/udp
# Restart policies and orchestrators read this. The first start creates the tables and may wait for the database
HEALTHCHECK --interval=60s --timeout=15s --start-period=90s --retries=3 CMD ["java", "-XX:TieredStopAtLevel=1", "-jar", "/opt/socialbox/socialbox-server.jar", "health"]
ENTRYPOINT ["java", "-XX:+UseCompactObjectHeaders", "-XX:G1PeriodicGCInterval=60000", "-XX:TrimNativeHeapInterval=60000", "-jar", "/opt/socialbox/socialbox-server.jar"]
CMD ["serve"]
