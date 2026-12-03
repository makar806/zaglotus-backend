FROM gradle:8.14.3-jdk21 AS build
WORKDIR /workspace
COPY . .
RUN --mount=type=cache,id=zaglotus-labs23-gradle,target=/home/gradle/.gradle,sharing=locked gradle :accounts:installDist :deadlines:installDist :pets:installDist :gateway:installDist --no-daemon

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/deadlines/build/install/deadlines/ ./
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:ActiveProcessorCount=2"
USER 10001:10001
EXPOSE 9090
ENTRYPOINT ["./bin/deadlines"]
