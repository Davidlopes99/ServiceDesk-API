FROM node:24-alpine AS frontend
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/main/ src/main/
COPY --from=frontend /build/frontend/dist frontend/dist/
RUN chmod +x mvnw && ./mvnw -B -Pfrontend -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl \
    && addgroup -S servicedesk && adduser -S -G servicedesk servicedesk
WORKDIR /app
COPY --from=build /build/target/servicedesk-api.jar app.jar
USER servicedesk
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
