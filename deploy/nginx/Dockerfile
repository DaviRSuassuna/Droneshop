FROM docker.io/library/node:24-alpine AS build
WORKDIR /build

RUN apk add --no-cache gzip
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci

COPY frontend/angular.json frontend/tsconfig*.json ./
COPY frontend/public/ ./public/
COPY frontend/src/ ./src/
RUN npx ng build --configuration production \
    && find dist/droneshop-web/browser -type f -size +1024c \
        \( -name '*.js' -o -name '*.css' -o -name '*.html' -o -name '*.svg' \
        -o -name '*.json' -o -name '*.txt' -o -name '*.webmanifest' -o -name '*.ico' \) \
        -exec gzip -k -9 {} +

FROM docker.io/library/nginx:1.29-alpine
COPY --from=build /build/dist/droneshop-web/browser/ /usr/share/nginx/html/
COPY deploy/nginx/default.conf /etc/nginx/conf.d/default.conf

HEALTHCHECK CMD wget -qO- http://127.0.0.1/nginx-health || exit 1
