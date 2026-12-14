FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/main/ src/main/
RUN chmod +x mvnw && ./mvnw -B -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl \
    && addgroup -S servicedesk && adduser -S -G servicedesk servicedesk
WORKDIR /app
COPY --from=build /build/target/servicedesk-api.jar app.jar
USER servicedesk
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
