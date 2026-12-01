# --- Этап 1: Сборка проекта ---
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

COPY pom.xml .
COPY shared-core/pom.xml shared-core/
COPY discovery-server/pom.xml discovery-server/
COPY user-service/pom.xml user-service/
COPY delivery-service/pom.xml delivery-service/
COPY courier-service/pom.xml courier-service/
COPY api-gateway/pom.xml api-gateway/
COPY config-server/pom.xml config-server/

RUN mvn dependency:go-offline -B
COPY . .
RUN mvn clean package -DskipTests -B

# --- Этап 2: Запуск ---
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

# Копируем jar-файл api-gateway
COPY --from=build /app/api-gateway/target/*.jar app.jar

# Укажите правильный порт (обычно 8080)
EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+UseSerialGC", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]