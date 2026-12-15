# syntax=docker/dockerfile:1

# ---- Build stage: install dependencies and build static files ----------------
FROM node:26.13.1-alpine AS build
WORKDIR /app
# The app's own packages (npm workspaces in packages/) must be in place for npm ci to link them.
COPY package.json package-lock.json ./
COPY packages packages
RUN npm ci --no-fund --no-audit
COPY . .
RUN npm run build

# ---- Runtime stage: nginx (non-root) serving the files ----------------------
FROM nginxinc/nginx-unprivileged:1.31.7-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=10s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/healthz >/dev/null || exit 1
