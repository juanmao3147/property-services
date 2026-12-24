# syntax=docker/dockerfile:1
# 构建上下文：仓库根目录
#   podman build -f deploy/backend.Dockerfile -t property-services-backend:local .
#   docker build -f deploy/backend.Dockerfile -t property-services-backend:local .

FROM docker.io/library/maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

# 利用依赖缓存层
COPY backend/pom.xml ./
RUN mvn -B -ntp -DskipTests dependency:go-offline

COPY backend/src ./src
RUN mvn -B -ntp -DskipTests package

FROM docker.io/library/eclipse-temurin:17-jre
WORKDIR /app

ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseG1GC -Dfile.encoding=UTF-8"

# 以非 root 用户运行
RUN groupadd --system app && useradd --system --gid app --no-create-home app

COPY --from=build /build/target/property-services-backend.jar /app/app.jar
RUN chown -R app:app /app

USER app
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
