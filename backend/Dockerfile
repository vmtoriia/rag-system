# Image of the backend (Spring Boot). Built by docker-compose.yml; see docs/RUN.md.
#
# Stage 1 compiles the application with Maven and Java 21.
# Stage 2 keeps only the Java runtime and the finished jar, so the final image is small.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# Dependencies first: they are downloaded again only when pom.xml changes
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
# The unit tests are run separately (mvnw test); here only the jar is built
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
