# ---------- build ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# 의존성 캐시: pom 먼저 복사해서 소스 변경 시 재다운로드를 피한다
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B clean package -DskipTests

# ---------- run ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar

# 512MB 무료 인스턴스 대응.
# 컨테이너 메모리의 70%만 힙으로 쓰고 나머지는 JVM 오버헤드(메타스페이스/스레드/CMUdict off-heap)에 남긴다.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k"

EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
