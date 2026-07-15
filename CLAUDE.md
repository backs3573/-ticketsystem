# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

「推し活チケット」- A fan-activity ticketing system built as a microservices architecture.

## Development Commands

### Backend (run from each service directory)

```bash
# auth-service (port 8081)
cd backend/auth-service
mvn spring-boot:run

# member-service (port 8082)
cd backend/member-service
mvn spring-boot:run
```

Build without running:
```bash
mvn package -DskipTests
```

Run a single test class:
```bash
mvn test -Dtest=ClassName
```

### Frontend (port 5173)

```bash
cd frontend
npm run dev       # dev server
npm run build     # production build
```

## Architecture

```
frontend/           React 18 + Vite SPA (port 5173)
backend/
  auth-service/     Spring Boot 3.3.4, Java 17 (port 8081)
  member-service/   Spring Boot 3.3.4, Java 17 (port 8082)
  component/        Shared Java source files (not a separate Maven module)
```

The frontend talks directly to both backend services — there is no API gateway.

### auth-service (`/api/auth`)

Issues JWT tokens. Key files:
- `auth/AuthController` — `POST /api/auth/login` → verifies password, returns JWT
- `UserService/API/SignupController` — `POST /api/auth/signup`
- `passwordreset/PasswordResetController` — `POST /api/auth/password-reset/request` / `confirm`; tokens stored as SHA-256 hashes in `password_reset_tokens` (30-min expiry, single-use); dev notifier logs the reset URL instead of sending email (design docs: `docs/design/password-reset-*.md`)
- `jwt/JwtService` — issues HS256 tokens; claims include `email` and `roles`
- `user/UserAccount` — JPA entity stored in PostgreSQL table `users`; roles stored as a plain string (e.g. `"ROLE_USER"`)
- `seed/DevDataInitializer` — seeds `demo@example.com` / `password` on startup
- Build output goes to `~/.cache/ticketsystem/auth-service/target` (configured in pom.xml)

### member-service (`/api/me`)

Validates JWTs issued by auth-service and manages member profiles. Key files:
- `jwt/JwtAuthFilter` — `OncePerRequestFilter` that extracts `sub` (userId) and `roles` claims and populates `SecurityContext`
- `jwt/JwtVerifier` — verifies JWT signature using the shared secret
- `member/MeController` — `GET/PUT /api/me`; `auth.getPrincipal()` returns the userId string

### Shared component (`backend/component/`)

Two loose files (`ErrorInfo.java`, `Userbean.java`) that are compiled into both services. They live under `backend/component/` but are referenced as `com.oshikatsu.auth.common.ErrorInfo` and `com.oshikatsu.component.Userbean` in the auth-service source. These are **not** a separate Maven module — they are copied/included via the build config.

### JWT flow

1. Client POSTs credentials to auth-service → receives `{ accessToken, tokenType, expiresIn, user }`
2. Client stores token in `localStorage` as `accessToken`
3. Client sends `Authorization: Bearer <token>` to member-service
4. member-service's `JwtAuthFilter` verifies and sets `Authentication`; controller reads `auth.getPrincipal()` as userId

### Database

Both services use PostgreSQL (dev/prod environment separation via Spring Profiles):
- **Development**: docker-compose postgres container (localhost:5432) with separate `authdb` and `memberdb` databases
- **Production**: Environment variables (DB_URL, DB_USERNAME, DB_PASSWORD)
- Schema managed by Flyway versioned SQL migrations (V1__Create_xxx_table.sql pattern, not Hibernate ddl-auto)
- Use `docker-compose up -d` to start local PostgreSQL; migrations run automatically on service startup

### Configuration (application.yml profiles)

Each service has three YAML files:
- `application.yml` — shared settings (port, profile activation, Flyway, JPA mode: validate)
- `application-dev.yml` — dev defaults (localhost PostgreSQL connection, dev JWT secret)
- `application-prod.yml` — prod env vars only (DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET, CORS_ALLOWED_ORIGINS required)

Active profile controlled by `SPRING_PROFILES_ACTIVE` env var (defaults to `dev`). Prod mode fails to start if env vars are not set (fail-fast validation).

Example prod startup:
```bash
export DB_URL="jdbc:postgresql://prod-db:5432/authdb"
export DB_USERNAME="auth_user"
export DB_PASSWORD="..." 
export JWT_SECRET="..." 
export CORS_ALLOWED_ORIGINS="https://example.com"
export SPRING_PROFILES_ACTIVE=prod
java -jar auth-service.jar
```

## Known Code Structure Issues

- `auth-service` has two coexisting package styles: `com.oshikatsu.auth.UserService.API` (older signup path) and `com.oshikatsu.auth.auth` (newer login path), both mapped under `/api/auth`.
- `backend/component/ErrorInfo.java` declares `package com.oshikatsu.user.constants` but is used as `com.oshikatsu.auth.common.ErrorInfo` — the actual copy in auth-service is at `auth/common/ErrorInfo.java`.
