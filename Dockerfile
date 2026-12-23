# Runtime-only image: the jars are built on the host first (mvn clean install -DskipITs), so the image build needs no
# Maven or internet access (this also avoids corporate TLS-inspection problems inside the build).
#   docker build --build-arg MODULE=opsmate-app        -t opsmate/app .
#   docker build --build-arg MODULE=opsmate-sba-server -t opsmate/sba .
FROM eclipse-temurin:25-jre
ARG MODULE
RUN groupadd --system app && useradd --system --gid app --home /app app && mkdir -p /app/logs && chown -R app:app /app
WORKDIR /app
COPY ${MODULE}/target/${MODULE}-*.jar /app/app.jar
USER app
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]