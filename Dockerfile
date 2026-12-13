FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
COPY data ./data
RUN mvn -B -DskipTests package

FROM python:3.12-slim AS mock-world
WORKDIR /app
COPY scripts/mock_world.py .
EXPOSE 9210
CMD ["python", "-u", "mock_world.py", "--port", "9210"]

FROM eclipse-temurin:17-jre AS relay
WORKDIR /app
COPY --from=build /build/target/relay-ai-1.0.0.jar relay-ai.jar
EXPOSE 8080
USER 10001
ENTRYPOINT ["java", "-jar", "/app/relay-ai.jar"]
