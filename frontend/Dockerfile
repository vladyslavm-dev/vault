FROM node:24-alpine3.23 AS base
FROM base AS deps
WORKDIR /app
COPY package.json package-lock.json* ./
RUN npm ci
FROM base AS builder
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .

ENV NODE_ENV=production
ARG API_URL=/backend
ARG WS_URL=/backend/ws
ARG IMPRESSUM_URL=https://vladyslavm.dev/de/impressum/
ARG CONTACT_URL=https://vladyslavm.dev/contact
RUN echo "export const environment = {" > src/environments/environment.ts && \
    echo "  production: true," >> src/environments/environment.ts && \
    echo "  apiUrl: '${API_URL}'," >> src/environments/environment.ts && \
    echo "  wsUrl: '${WS_URL}'," >> src/environments/environment.ts && \
    echo "  impressumUrl: '${IMPRESSUM_URL}'," >> src/environments/environment.ts && \
    echo "  contactUrl: '${CONTACT_URL}'," >> src/environments/environment.ts && \
    echo "};" >> src/environments/environment.ts

RUN npx ng build --configuration production
FROM nginx:1.29-alpine AS runner
COPY --from=builder /app/dist/vault-ui/browser /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 3000
CMD ["nginx", "-g", "daemon off;"]
