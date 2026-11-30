FROM maven:3.10.2-eclipse-temurin-25 AS build
WORKDIR /work
COPY pom.xml .
COPY src src
RUN mvn -B -ntp package

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /work/target/rag-lab.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
