# Imagem oficial do Maven: o download do Maven Wrapper dentro do container falha na validação do hash.
FROM docker.io/library/maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build

COPY pom.xml ./
RUN mvn -B -q dependency:go-offline

COPY src/ src/
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:25-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 1001 aeria \
    && useradd --uid 1001 --gid 1001 --no-create-home aeria

WORKDIR /app
COPY --from=build /build/target/quarkus-app/ ./
ENV QUARKUS_PROFILE=prod \
    JAVA_OPTS="-XX:MaxRAMPercentage=75"
USER aeria
EXPOSE 8080
HEALTHCHECK CMD curl -fsS http://localhost:8080/q/health/ready || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar quarkus-run.jar"]
