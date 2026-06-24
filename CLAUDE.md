# CLAUDE.md

Development guide for Claude Code working with the "推し活チケット" (Oshi Katsu Ticket) fan-activity ticketing system.

## Project Overview

**"推し活チケット"** is a microservices-based fan-activity ticketing platform. It demonstrates a complete authentication and user management flow across two independent Spring Boot services with a React frontend.

**Core Architecture:**
- **Microservices:** Auth service (JWT issuer) + Member service (profile manager)
- **Frontend:** React 18 SPA with Vite, no API gateway
- **Database:** Separate H2 in-memory databases per service (reset on restart)
- **Authentication:** Stateless JWT (HS256) with email/password login

---

## Quick Start

### Start All Services (3 terminals)

**Terminal 1: Auth Service (port 8081)**
```bash
cd backend/auth-service
mvn spring-boot:run
```

**Terminal 2: Member Service (port 8082)**
```bash
cd backend/member-service
mvn spring-boot:run
```

**Terminal 3: Frontend (port 5173)**
```bash
cd frontend
npm run dev
```

**Test Login:**
- URL: `http://localhost:5173`
- Email: `demo@example.com` (seeded on auth-service startup)
- Password: `password`

### Quick Build

```bash
# Without running
mvn package -DskipTests

# Run single test class
mvn test -Dtest=ClassName
```

---

## Architecture Deep Dive

### Directory Structure

```
-ticketsystem/
├── backend/
│   ├── auth-service/          (Port 8081: JWT issuer & user registration)
│   │   ├── src/main/java/com/oshikatsu/auth/
│   │   │   ├── auth/                    (Login path)
│   │   │   │   ├── AuthController.java  [POST /api/auth/login]
│   │   │   │   └── dto/
│   │   │   ├── UserService/API/         (Signup path - older package style)
│   │   │   │   └── SignupController.java [POST /api/auth/signup]
│   │   │   ├── user/
│   │   │   │   ├── UserAccount.java     (JPA Entity: user_accounts table)
│   │   │   │   ├── UserAccountRepository.java
│   │   │   │   └── SignupService.java
│   │   │   ├── jwt/
│   │   │   │   └── JwtService.java      (Issues HS256 tokens)
│   │   │   ├── config/
│   │   │   │   └── SecurityConfig.java
│   │   │   ├── common/
│   │   │   │   └── ErrorInfo.java
│   │   │   ├── seed/
│   │   │   │   └── DevDataInitializer.java (Seeds demo@example.com)
│   │   │   └── component/
│   │   │       └── Userbean.java        (Shared DTO)
│   │   ├── src/main/resources/
│   │   │   └── application.yml
│   │   └── pom.xml
│   │
│   ├── member-service/        (Port 8082: JWT validation & member profiles)
│   │   ├── src/main/java/com/oshikatsu/member/
│   │   │   ├── member/
│   │   │   │   ├── MeController.java    [GET/PUT /api/me]
│   │   │   │   ├── MemberProfile.java   (JPA Entity: member_profiles table)
│   │   │   │   └── MemberProfileRepository.java
│   │   │   ├── jwt/
│   │   │   │   ├── JwtAuthFilter.java   (OncePerRequestFilter)
│   │   │   │   └── JwtVerifier.java     (Signature validation)
│   │   │   └── config/
│   │   │       └── SecurityConfig.java
│   │   ├── src/main/resources/
│   │   │   └── application.yml
│   │   └── pom.xml
│   │
│   └── component/             (Shared Java source — NOT a Maven module)
│       ├── Userbean.java
│       └── ErrorInfo.java
│
├── frontend/
│   ├── src/
│   │   ├── main.jsx           (React entry point)
│   │   └── ui/
│   │       ├── App.jsx        (Single-page app: login + profile management)
│   │       └── styles.css
│   ├── index.html
│   ├── vite.config.js
│   └── package.json
│
├── CLAUDE.md                  (This file)
├── LICENSE
└── .cursorignore
```

---

## Services & API Endpoints

### Auth Service (`/api/auth` on port 8081)

**Database:** H2 in-memory (`authdb`)

```sql
CREATE TABLE user_accounts (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  email VARCHAR(255) NOT NULL UNIQUE,
  password_hash VARCHAR(255) NOT NULL,
  roles VARCHAR(255) NOT NULL  -- e.g., "ROLE_USER"
);
```

**Endpoints:**

| Method | Path | Request Body | Response | Purpose |
|--------|------|--------------|----------|---------|
| POST | `/api/auth/login` | `{ email, password }` | `{ accessToken, tokenType, expiresInSeconds, user: { id, email } }` | Authenticate and issue JWT |
| POST | `/api/auth/signup` | `{ email, password }` | `{ user: { id, email } }` | Register new user |

**Key Files:**
- `auth/AuthController.java` — Login entry point
- `jwt/JwtService.java` — Issues HS256 tokens (claims: email, roles)
- `user/SignupService.java` — Registration business logic
- `seed/DevDataInitializer.java` — Seeds demo account on startup
- `config/SecurityConfig.java` — CORS, password encoding (BCrypt), public endpoints

**Seeded Demo Account:**
- Email: `demo@example.com`
- Password: `password`
- Created via `DevDataInitializer` bean on application startup

---

### Member Service (`/api/me` on port 8082)

**Database:** H2 in-memory (`memberdb`)

```sql
CREATE TABLE member_profiles (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id VARCHAR(64) NOT NULL UNIQUE,  -- From JWT subject (user ID)
  display_name VARCHAR(100) NOT NULL,
  favorite_artist VARCHAR(100),
  created_at TIMESTAMP NOT NULL
);
```

**Endpoints:**

| Method | Path | Auth | Request Body | Response | Purpose |
|--------|------|------|--------------|----------|---------|
| GET | `/api/me` | Required | — | `{ userId, displayName, favoriteArtist, createdAt }` | Fetch user profile (auto-create if not exists) |
| PUT | `/api/me` | Required | `{ displayName, favoriteArtist }` | `{ userId, displayName, favoriteArtist, createdAt }` | Update user profile |

**Key Files:**
- `jwt/JwtAuthFilter.java` — OncePerRequestFilter that validates Bearer tokens and populates SecurityContext
- `jwt/JwtVerifier.java` — Verifies JWT signature using shared secret
- `member/MeController.java` — Extracts userId from `Authentication.getPrincipal()` and handles GET/PUT
- `config/SecurityConfig.java` — Filter chain setup, CORS configuration

**Authorization Header Required:**
```
Authorization: Bearer <accessToken>
```

---

## Authentication Flow

### Complete JWT Journey

1. **User Login**
   - Frontend POSTs credentials to auth-service: `POST http://localhost:8081/api/auth/login`
   - Request: `{ email: "demo@example.com", password: "password" }`
   
2. **Token Issuance**
   - Auth-service validates credentials against `user_accounts` table
   - BCrypt password verification
   - `JwtService.issueToken()` creates signed JWT
   - Returns: `{ accessToken: "eyJ...", tokenType: "Bearer", expiresInSeconds: 3600, user: { id, email } }`

3. **Token Storage**
   - Frontend stores `accessToken` in `localStorage` under key `"accessToken"`

4. **Authenticated Request to Member Service**
   - Frontend sends: `GET http://localhost:8082/api/me`
   - Header: `Authorization: Bearer <accessToken>`

5. **Token Validation (Member Service)**
   - `JwtAuthFilter.doFilterInternal()` extracts token from header
   - `JwtVerifier.verifyAndGetClaims()` validates:
     - Signature (using shared HS256 secret)
     - Issuer claim (`oss  ikatsu-auth`)
     - Token expiration
   - Extracts claims: `sub` (userId) and `roles`

6. **SecurityContext Population**
   - Filter creates `UsernamePasswordAuthenticationToken`
   - Sets `Authentication` in `SecurityContextHolder`

7. **Controller Access**
   - `MeController.me()` calls `SecurityContextHolder.getContext().getAuthentication().getPrincipal()`
   - Returns userId as String
   - Query/create member profile using userId

### JWT Payload Example

```json
{
  "iss": "oshikatsu-auth",
  "sub": "1",                        // User ID (Long converted to String)
  "iat": 1700000000,
  "exp": 1700003600,
  "email": "demo@example.com",
  "roles": "ROLE_USER"
}
```

---

## Configuration

### Auth Service: `application.yml`

```yaml
server:
  port: 8081

spring:
  datasource:
    url: jdbc:h2:mem:authdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL
    driverClassName: org.h2.Driver
  jpa:
    hibernate.ddl-auto: update
    show-sql: false
  h2.console.enabled: true

app:
  jwt:
    issuer: oshikatsu-auth
    secret: "dev-secret-change-me-dev-secret-change-me"  # Min 32 bytes (256 bits)
    expiresSeconds: 3600                                  # 1 hour
  cors:
    allowedOrigins: "http://localhost:5173"

management:
  endpoints.web.exposure.include: "health,info"
```

### Member Service: `application.yml`

```yaml
server:
  port: 8082

spring:
  datasource:
    url: jdbc:h2:mem:memberdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL
    driverClassName: org.h2.Driver
  jpa:
    hibernate.ddl-auto: update
  h2.console.enabled: true

app:
  jwt:
    issuer: oshikatsu-auth
    secret: "dev-secret-change-me-dev-secret-change-me"  # MUST match auth-service
  cors:
    allowedOrigins: "http://localhost:5173"

management:
  endpoints.web.exposure.include: "health,info"
```

### Critical Configuration Notes

1. **JWT Secret Must Match**
   - Both services must use the **exact same** JWT secret for signature validation
   - Minimum 32 bytes (256 bits) recommended for HS256
   - Development value: `"dev-secret-change-me-dev-secret-change-me"` (42 bytes)

2. **CORS Configuration**
   - Frontend URL: `http://localhost:5173`
   - Allowed methods: `GET, POST, PUT, DELETE, OPTIONS`
   - Credentials: `true`
   - If frontend URL changes, both services must be updated

3. **H2 Console Access**
   - Auth service: `http://localhost:8081/h2-console` (database: `authdb`)
   - Member service: `http://localhost:8082/h2-console` (database: `memberdb`)
   - Default JDBC URL auto-detected; just click "Connect"

4. **In-Memory Databases**
   - Data persists only while service is running
   - Restart clears all data and re-runs `DevDataInitializer`

---

## Frontend Details

### App Component (`src/ui/App.jsx`)

**Single-page application with two main states:**
1. **Unauthenticated:** Login form
2. **Authenticated:** Member profile view/edit

**Hardcoded Backend URLs:**
```javascript
const AUTH_BASE = "http://localhost:8081";
const MEMBER_BASE = "http://localhost:8082";
```

**State Variables:**
```javascript
email, password         // Login form
loginError, saveStatus  // User feedback messages
me                      // Fetched profile: { userId, displayName, favoriteArtist, createdAt }
loadingMe              // Loading indicator for profile fetch
token                  // JWT token from localStorage
```

**Key Functions:**

```javascript
handleLogin()     // POST /api/auth/login → store token → fetch profile
handleLogout()    // Clear token & profile state
fetchMe()         // GET /api/me (auto-creates profile on first call)
handleUpdateMe()  // PUT /api/me → update displayName, favoriteArtist
```

**Token Management:**
- Stored in: `localStorage.getItem("accessToken")`
- Sent as: `Authorization: Bearer <token>` header
- On mount: Auto-fetch profile if token exists
- On logout: Clear both token and profile state

**Profile Auto-Creation:**
- Member service's `GET /api/me` endpoint automatically creates a profile if none exists
- Default displayName: user's email
- Default favoriteArtist: empty

---

## Dependencies

### Spring Boot 3.3.4 (Both Services)

```xml
<!-- Core Web & Security -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-web</artifactId>
</dependency>
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-security</artifactId>
</dependency>

<!-- Data Access & ORM -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>

<!-- In-Memory Database -->
<dependency>
  <groupId>com.h2database</groupId>
  <artifactId>h2</artifactId>
  <scope>runtime</scope>
</dependency>

<!-- JWT Processing -->
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-api</artifactId>
  <version>0.12.6</version>
</dependency>
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-impl</artifactId>
  <version>0.12.6</version>
  <scope>runtime</scope>
</dependency>
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-jackson</artifactId>
  <version>0.12.6</version>
  <scope>runtime</scope>
</dependency>

<!-- Validation -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-validation</artifactId>
</dependency>

<!-- Testing -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-test</artifactId>
  <scope>test</scope>
</dependency>
```

### Frontend (React 18 + Vite)

```json
{
  "react": "^18.3.1",
  "react-dom": "^18.3.1",
  "vite": "^5.4.8",
  "@vitejs/plugin-react": "^4.3.1"
}
```

---

## Known Issues & Code Quality Notes

### 1. Package Organization Inconsistency

Auth-service has **two different package structures** for login/signup:
- **Login:** `com.oshikatsu.auth.auth.AuthController`
- **Signup:** `com.oshikatsu.auth.UserService.API.SignupController`

Both endpoints are under `/api/auth/**` but exist in different package hierarchies. **Recommendation:** Consolidate to single package structure (e.g., `com.oshikatsu.auth.api`) in future refactoring.

### 2. Shared Component File Issues

- `backend/component/ErrorInfo.java` declares package as `com.oshikatsu.user.constants`
- Actual usage: `com.oshikatsu.auth.common.ErrorInfo`
- Auth-service has its own copy at `auth/common/ErrorInfo.java`

- `backend/component/Userbean.java` exists but is incomplete/not used in build

**Recommendation:** Remove shared component directory; each service should own its own source files.

### 3. User ID Type Inconsistency

- Auth-service: Stores user ID as `Long` in database
- JWT: ID converted to String for `sub` claim
- Member-service: Treats ID as String
- No validation that JWT `sub` matches actual user ID format

**Recommendation:** Either use UUIDs or consistent Long handling.

### 4. JWT Secret in Version Control

Development secret hardcoded in `application.yml`. Acceptable for dev environments but **MUST be externalized** (environment variables, config server) for production.

### 5. No Input Validation on Signup

Signup endpoint does not enforce password requirements (length, complexity). Auth-service accepts any password.

**Recommendation:** Add validation:
```java
@Pattern(regexp = "^.{12,}$")  // Min 12 chars
private String password;
```

---

## Development Workflow

### Adding a New API Endpoint

**Example: New POST `/api/auth/refresh` endpoint in auth-service**

1. Create DTO in `auth/dto/RefreshRequest.java`:
```java
public record RefreshRequest(String refreshToken) {}
```

2. Add method to `AuthController.java`:
```java
@PostMapping("/refresh")
public ResponseEntity<LoginResponse> refresh(@RequestBody RefreshRequest req) {
    // Implementation
}
```

3. Update CORS in `SecurityConfig.java` if needed:
```java
.requestMatchers("/api/auth/**").permitAll()
```

4. Test via cURL or frontend

### Modifying JWT Claims

1. Edit `JwtService.issuToken()` to add new claims
2. Update `JwtVerifier.verifyAndGetClaims()` to extract them
3. Update `MeController` if member-service needs the claim

**Important:** Both services must handle claim changes; test both login and profile fetch workflows.

### Database Schema Changes

1. Modify `UserAccount.java` or `MemberProfile.java` (JPA entity)
2. Spring Boot Hibernate auto-generates DDL changes (set `ddl-auto: update`)
3. H2 console shows schema: `http://localhost:8081/h2-console`
4. Restart service to apply changes (clears in-memory data)

---

## Testing

### Unit Tests

```bash
# All tests in a service
cd backend/auth-service
mvn test

# Single test class
mvn test -Dtest=AuthControllerTest

# Run and skip compilation
mvn test -DskipTests
```

### Manual Testing

1. **Start all three services** (see Quick Start)
2. **Login:** Open `http://localhost:5173`, use `demo@example.com` / `password`
3. **View Profile:** Should auto-load after login
4. **Edit Profile:** Change displayName or favoriteArtist, click Save
5. **H2 Console:** Inspect databases at `/h2-console`
   - Auth: `http://localhost:8081/h2-console` (check `user_accounts`)
   - Member: `http://localhost:8082/h2-console` (check `member_profiles`)

### cURL Examples

**Login:**
```bash
curl -X POST http://localhost:8081/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{ "email": "demo@example.com", "password": "password" }'
```

**Fetch Profile (replace TOKEN):**
```bash
curl -X GET http://localhost:8082/api/me \
  -H "Authorization: Bearer TOKEN"
```

**Update Profile:**
```bash
curl -X PUT http://localhost:8082/api/me \
  -H "Authorization: Bearer TOKEN" \
  -H "Content-Type: application/json" \
  -d '{ "displayName": "New Name", "favoriteArtist": "Artist Name" }'
```

---

## Deployment Checklist

Before deploying to production:

- [ ] Change JWT secret to cryptographically strong 32+ byte value
- [ ] Store JWT secret in environment variable or secrets manager (not in code)
- [ ] Update CORS `allowedOrigins` to production frontend URL
- [ ] Enable HTTPS on all services
- [ ] Replace H2 in-memory databases with persistent PostgreSQL/MySQL
- [ ] Add input validation (email, password complexity, name length)
- [ ] Implement password reset / account recovery flow
- [ ] Add logging and monitoring (Spring Boot Actuator, observability stack)
- [ ] Run security audit on dependencies (`mvn dependency-check:check`)
- [ ] Set up CI/CD pipeline
- [ ] Load test with realistic user scenarios
- [ ] Create backup/restore procedures for persistent databases

---

## Useful Links

- **H2 Console Auth Service:** `http://localhost:8081/h2-console`
- **H2 Console Member Service:** `http://localhost:8082/h2-console`
- **Frontend Dev Server:** `http://localhost:5173`
- **Spring Boot Actuator (Auth):** `http://localhost:8081/actuator`
- **Spring Boot Actuator (Member):** `http://localhost:8082/actuator`

---

## Contact & Support

For questions or issues working on this project:
- Check application logs: `target/` directory in each service
- Verify both services are running and ports are accessible
- Check JWT secret matches between services
- Review H2 console to inspect database state
