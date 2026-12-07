# Сборка
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q package -DskipTests

# Запуск
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 app && mkdir -p /data/photos && chown app /data/photos
WORKDIR /app
COPY --from=build /src/target/photo-checker.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
