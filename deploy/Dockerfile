# Runtime-only image: the JAR is built on your PC by deploy-backend.sh, so the small VM never
# runs Maven. eclipse-temurin images exist for both x86 (AMD) and ARM (Ampere) VMs.
FROM eclipse-temurin:21-jre

RUN useradd --system --uid 10001 app && mkdir /data && chown app /data
WORKDIR /app
COPY app.jar app.jar
USER app

ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
