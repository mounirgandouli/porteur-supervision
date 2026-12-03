FROM node:20-alpine AS build
WORKDIR /app
COPY package.json ./
RUN npm install
COPY . .
RUN npx ng build --configuration production

FROM nginx:alpine
# correctifs de sécurité de l'image de base (Trivy : bibliothèques Alpine corrigeables)
RUN apk upgrade --no-cache
# infra/nginx/nginx.conf, fourni par le contexte de build supplémentaire « nginx » (infra/docker-compose.yml)
COPY --from=nginx nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/supervision/browser /usr/share/nginx/html
EXPOSE 80
