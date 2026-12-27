FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml pom.xml
COPY contracts contracts
COPY services services
RUN mvn -pl services/processing-service -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system clouddoc \
    && useradd --system --gid clouddoc --home-dir /app clouddoc
WORKDIR /app
COPY --from=build --chown=clouddoc:clouddoc /workspace/services/processing-service/target/processing-service-*.jar app.jar
USER clouddoc
EXPOSE 8083
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
