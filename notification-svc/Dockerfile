FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/target/notification-svc.jar /app/notification-svc.jar
USER 10001:10001
EXPOSE 8095
ENTRYPOINT ["java", "-jar", "/app/notification-svc.jar"]
