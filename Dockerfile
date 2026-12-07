# syntax=docker/dockerfile:1
# 1단계: 빌드 (Gradle wrapper 사용 -> 레포의 gradlew 가 필요)
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
# Windows 에서 커밋하면 실행 권한이 빠질 수 있어서 부여
RUN --mount=type=secret,id=packages_user,env=NIRVANA_PACKAGES_USER,required=true \
    --mount=type=secret,id=packages_token,env=NIRVANA_PACKAGES_TOKEN,required=true \
    chmod +x gradlew \
 && ./gradlew --no-daemon clean bootJar -x test
# build/libs 에 *-plain.jar 가 같이 생길 수 있어서 제외하고 실행용 jar 하나만 고름
RUN cp "$(ls build/libs/*.jar | grep -v -- '-plain.jar' | head -n 1)" /app/app.jar

# 2단계: 실행 (JRE 만 있는 작은 이미지)
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/app.jar app.jar
# 포트는 docker run 의 -e SERVER_PORT 로 정해짐 (Spring 이 SERVER_PORT 를 server.port 로 읽음)
ENTRYPOINT ["java", "-jar", "app.jar"]
