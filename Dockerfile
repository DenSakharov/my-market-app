# syntax=docker/dockerfile:1

FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /build

COPY . .

RUN --mount=type=cache,id=mymarket-maven,target=/root/.m2,sharing=locked \
    mvn -B package -Dmaven.test.skip=true


FROM eclipse-temurin:21-jre AS market-app

WORKDIR /app

COPY --from=build /build/market-app/target/my-market-app-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]


FROM eclipse-temurin:21-jre AS payment-service

WORKDIR /app

COPY --from=build /build/payment-service/target/payment-service-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "/app/app.jar"]