# Stage 1: build the application with Maven
FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /app

# Copy only pom.xml first so that dependencies are cached between builds
COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

# Stage 2: run the application with a Java runtime
FROM eclipse-temurin:21-jre
WORKDIR /app

# Run as a non-root user. The images are stored in /data/images.
RUN useradd --system app && mkdir -p /data/images && chown app /data/images
USER app

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
