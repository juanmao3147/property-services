# syntax=docker/dockerfile:1
# 构建上下文：仓库根目录（需同时复制 deploy/nginx/default.conf 与 admin-web/）
#   podman build -f deploy/admin-web.Dockerfile -t property-services-admin:local .
#   docker build -f deploy/admin-web.Dockerfile -t property-services-admin:local .

FROM docker.io/library/node:22-alpine AS build
WORKDIR /build

COPY admin-web/package*.json ./
RUN npm ci

COPY admin-web/ ./
RUN npm run build

FROM docker.io/library/nginx:1.27-alpine
COPY deploy/nginx/default.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/dist /usr/share/nginx/html
EXPOSE 80
