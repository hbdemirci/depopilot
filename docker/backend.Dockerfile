# server ve assistant için ortak imaj (ADR-012). Modül MODULE argümanıyla seçilir; derleme bağlamı repo köküdür.
#   docker build -f docker/backend.Dockerfile --build-arg MODULE=server .
FROM eclipse-temurin:21-jdk AS build
ARG MODULE
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY server/pom.xml server/
COPY assistant/pom.xml assistant/
COPY e2e/pom.xml e2e/
COPY ${MODULE}/src ${MODULE}/src
# Testler CI'da koşar; imaj derlemesi yalnızca çalıştırılabilir jar'ı üretir.
RUN --mount=type=cache,target=/root/.m2 \
    sh ./mvnw -B -ntp -pl ${MODULE} package -Dmaven.test.skip=true \
    && mv ${MODULE}/target/${MODULE}-*-exec.jar /app.jar

# Alpine değil: OR-Tools'un native kütüphaneleri glibc ister.
FROM eclipse-temurin:21-jre
ENV TZ=Europe/Istanbul
WORKDIR /app
RUN useradd --system --uid 10001 --home-dir /app depopilot
COPY --from=build /app.jar app.jar
USER depopilot
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
