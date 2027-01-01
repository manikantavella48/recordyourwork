FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /app

COPY backend/pom.xml ./pom.xml
RUN mvn -B dependency:go-offline

COPY backend/src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S app && adduser -S app -G app

COPY --from=build /app/target/*.jar /app/app.jar
COPY web /app/web
RUN rm -rf /app/web/tests /app/web/server.mjs && chown -R app:app /app

USER app

ENV SPRING_PROFILES_ACTIVE=cloud \
    APP_STATIC_WEB_DIR=/app/web \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65 -XX:+UseSerialGC -Xss512k -XX:ReservedCodeCacheSize=48m"

EXPOSE 10000
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
