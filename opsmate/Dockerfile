# One Dockerfile for both OpsMate modules:
#   docker build --build-arg MODULE=opsmate-app        -t opsmate/app .
#   docker build --build-arg MODULE=opsmate-sba-server -t opsmate/sba .
FROM maven:3.9-eclipse-temurin-25 AS build
ARG MODULE
WORKDIR /src
COPY pom.xml .
COPY opsmate-sba-server/pom.xml opsmate-sba-server/
COPY opsmate-app/pom.xml opsmate-app/
RUN mvn -q -B -pl ${MODULE} -am dependency:go-offline || true
COPY . .
RUN mvn -q -B -pl ${MODULE} -am -DskipTests package

FROM eclipse-temurin:25-jre
ARG MODULE
RUN groupadd --system app && useradd --system --gid app --home /app app && mkdir -p /app/logs && chown -R app:app /app
WORKDIR /app
COPY --from=build /src/${MODULE}/target/${MODULE}-*.jar /app/app.jar
USER app
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
