FROM node:22-bookworm-slim AS pdf
WORKDIR /pdf
COPY pdf/package.json pdf/package-lock.json ./
RUN npm ci --omit=dev
COPY pdf/render.mjs ./

FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew build.gradle.kts settings.gradle.kts ./
COPY gradle/ gradle/
COPY src/main/ src/main/
RUN ./gradlew --no-daemon bootJar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/build/libs/gestacolhe.jar ./gestacolhe.jar
COPY --from=pdf /usr/local/bin/node /usr/local/bin/node
COPY --from=pdf /pdf /app/pdf
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/gestacolhe.jar"]
