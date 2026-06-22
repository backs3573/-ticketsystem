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
- `jwt/JwtService` — issues HS256 tokens; claims include `email` and `roles`
- `user/UserAccount` — JPA entity stored in H2 (`authdb`); roles stored as a plain string (e.g. `"ROLE_USER"`)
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

Both services use H2 in-memory with `MODE=PostgreSQL`:
- auth-service: `jdbc:h2:mem:authdb`
- member-service: `jdbc:h2:mem:memberdb`
- H2 console enabled at `/h2-console` on each service

### JWT config (application.yml)

```yaml
app:
  jwt:
    issuer: oshikatsu-auth
    secret: "dev-secret-change-me-dev-secret-change-me"   # same in both services
    expiresSeconds: 3600   # auth-service only
  cors:
    allowedOrigins: "http://localhost:5173"
```

The secret must be identical in both services.

## Known Code Structure Issues

- `auth-service` has two coexisting package styles: `com.oshikatsu.auth.UserService.API` (older signup path) and `com.oshikatsu.auth.auth` (newer login path), both mapped under `/api/auth`.
- `backend/component/ErrorInfo.java` declares `package com.oshikatsu.user.constants` but is used as `com.oshikatsu.auth.common.ErrorInfo` — the actual copy in auth-service is at `auth/common/ErrorInfo.java`.
