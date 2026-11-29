# Imagen para desplegar en Render (u otro servicio con Docker).
# Etapa 1: compila el frontend React.
FROM node:22-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# Etapa 2: empaqueta el JAR con el frontend dentro (igual que scripts/Build-Release.ps1).
FROM eclipse-temurin:21-jdk AS backend
WORKDIR /app/backend
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
# sed quita los CRLF por si el repo se clono en Windows.
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY backend/src src
COPY --from=frontend /app/frontend/dist src/main/resources/static
# Las pruebas ya corren en local/CI; se omiten aqui para que el build quepa en el plan gratuito.
RUN ./mvnw -B -q clean package -DskipTests && cp target/tickets-*.jar /app/app.jar

# Etapa 3: imagen final solo con el JRE.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=backend /app/app.jar app.jar
ENV SPRING_PROFILES_ACTIVE=prod \
    SERVER_ADDRESS=0.0.0.0 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC"
EXPOSE 8080
# Render indica el puerto en la variable PORT.
CMD ["sh", "-c", "exec java $JAVA_OPTS -Dserver.port=${PORT:-8080} -jar app.jar"]
