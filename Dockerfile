# Imagen para publicar Respira Belleza en la nube (Render, Zeabur, ClawCloud...)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/respira-belleza.jar app.jar
RUN mkdir -p /app/uploads
ENV JAVA_OPTS="-Xmx384m"
EXPOSE 8080
# Si el hosting entrega DB_HOST/DB_PORT/DB_NAME (Render), se arma DB_URL;
# si entrega DB_URL directamente (jdbc:postgresql://...), se usa tal cual.
CMD ["sh", "-c", "if [ -z \"$DB_URL\" ] && [ -n \"$DB_HOST\" ]; then export DB_URL=\"jdbc:postgresql://$DB_HOST:${DB_PORT:-5432}/$DB_NAME\"; fi; exec java $JAVA_OPTS -jar app.jar"]
