# --- Estagio 1: build
FROM node:20-alpine AS build
WORKDIR /app

COPY package*.json ./
RUN npm ci

COPY . .

# O Vite congela estas variaveis DENTRO do pacote, no momento do build --
# nao da para trocar depois sem reconstruir. Por isso elas sao argumentos
# de build e nao variaveis de ambiente do container.
#
# VITE_API_URL fica VAZIO de proposito em producao: o Caddy serve o portal
# e a API na MESMA origem, e o api.js ja cai em '/' quando a variavel nao
# existe. Mesma origem significa zero problema de CORS.
ARG VITE_API_URL=""
ARG VITE_KEYCLOAK_URL
ARG VITE_KEYCLOAK_REALM=georural
ARG VITE_KEYCLOAK_CLIENT_ID=georural-front
ENV VITE_API_URL=$VITE_API_URL \
    VITE_KEYCLOAK_URL=$VITE_KEYCLOAK_URL \
    VITE_KEYCLOAK_REALM=$VITE_KEYCLOAK_REALM \
    VITE_KEYCLOAK_CLIENT_ID=$VITE_KEYCLOAK_CLIENT_ID

RUN npm run build

# --- Estagio 2: execucao
FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]