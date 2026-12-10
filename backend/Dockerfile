# 백엔드 이미지. 테스트는 CI(deploy 워크플로의 test 단계)에서 먼저 돌리고, 여기서는 jar만 만든다.
# 저장소 루트에서 빌드한다: docker build -f backend/Dockerfile . (넣을 파일은 Dockerfile.dockerignore)
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src/backend
# 의존성을 먼저 받아 두면 소스만 바뀌었을 때 이 층을 다시 쓴다
COPY backend/gradlew backend/settings.gradle backend/build.gradle backend/gradle.properties ./
COPY backend/gradle gradle
RUN ./gradlew dependencies --no-daemon -q > /dev/null
# 영수증 품목의 분류를 맞출 재료 목록. 프론트 검색과 같은 파일을 jar에 넣는다 (ADR 0024)
COPY frontend/src/items/commonItems.json frontend/src/items/ingredients.json /src/frontend/src/items/
COPY backend/src src
RUN ./gradlew bootJar --no-daemon -q -x test \
 && cp "$(find build/libs -name '*.jar' ! -name '*-plain.jar')" app.jar

FROM eclipse-temurin:25-jre
# root가 아닌 사용자로 실행. 영수증 이미지 폴더는 이 사용자 소유로 만들어 두면 볼륨이 처음 붙을 때 소유자를 따라간다
RUN useradd --system --uid 10001 app && mkdir -p /data/uploads && chown app /data/uploads
WORKDIR /app
COPY --from=build /src/backend/app.jar app.jar
USER app
# 컨테이너 메모리 상한(compose의 mem_limit) 안에서 힙을 잡는다
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError" \
    RECEIPT_UPLOAD_DIR=/data/uploads
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
