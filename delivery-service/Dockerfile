# --- Этап 1: Сборка проекта ---
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

# Сначала копируем только pom.xml, чтобы закешировать зависимости
COPY pom.xml .
COPY shared-core/pom.xml shared-core/
COPY discovery-server/pom.xml discovery-server/
COPY user-service/pom.xml user-service/
COPY delivery-service/pom.xml delivery-service/
COPY courier-service/pom.xml courier-service/
COPY api-gateway/pom.xml api-gateway/
COPY config-server/pom.xml config-server/

# Скачиваем зависимости (этот слой будет кешироваться)
RUN mvn dependency:go-offline -B

# Копируем весь исходный код и собираем проект
COPY . .
RUN mvn clean package -DskipTests -B

# --- Этап 2: Запуск ---
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

# Копируем собранный jar-файл из предыдущего этапа
# ВАЖНО: Замените 'discovery-server' на имя вашего сервиса
COPY --from=build /app/delivery-service/target/*.jar app.jar

# Открываем порт, который слушает сервис (из ваших yml-файлов: 8761, 8081 и т.д.)
EXPOSE 8082

# Команда для запуска
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+UseSerialGC", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]