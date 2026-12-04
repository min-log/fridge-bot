# 웹 이미지: 프론트를 빌드해 Caddy에 넣는다. Caddy가 정적 파일과 /api 프록시, HTTPS를 맡는다 (ADR 0014).
# 빌드 위치는 저장소 루트: docker build -f deploy/web.Dockerfile .
FROM node:24-alpine AS build
WORKDIR /src
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend ./
RUN npm run build

FROM caddy:2-alpine
COPY deploy/Caddyfile /etc/caddy/Caddyfile
COPY --from=build /src/dist /srv
