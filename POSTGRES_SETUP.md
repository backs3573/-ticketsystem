# PostgreSQL インフラ構築手順書

## 概要
H2 インメモリデータベースから PostgreSQL に移行します。Docker を使用してローカル環境に Postgres を構築します。

---

## Step 1: Docker Compose で PostgreSQL を起動

プロジェクトルートに `docker-compose.yml` を作成します。

**作成場所**: `c:\Users\load-\OneDrive\デスクトップ\project\-ticketsystem\docker-compose.yml`

```yaml
version: '3.8'

services:
  postgres:
    image: postgres:16-alpine
    container_name: ticketsystem-postgres
    environment:
      POSTGRES_ROOT_PASSWORD: postgres
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD: postgres
    ports:
      - "5432:5432"
    volumes:
      - postgres_data:/var/lib/postgresql/data
      - ./init-scripts:/docker-entrypoint-initdb.d
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres"]
      interval: 10s
      timeout: 5s
      retries: 5

volumes:
  postgres_data:
```

**実行コマンド**:
```bash
cd c:\Users\load-\OneDrive\デスクトップ\project\-ticketsystem
docker-compose up -d
```

確認:
```bash
docker ps  # postgres コンテナが running 状態か確認
```

---

## Step 2: 初期化スクリプト作成

`init-scripts` ディレクトリを作成して、データベースとユーザーを初期化します。

**作成場所**: `c:\Users\load-\OneDrive\デスクトップ\project\-ticketsystem\init-scripts\01-init.sql`

```sql
-- auth-service 用データベースとユーザー
CREATE DATABASE authdb;
CREATE USER auth_user WITH PASSWORD 'auth_password';
ALTER ROLE auth_user WITH CREATEDB;
GRANT ALL PRIVILEGES ON DATABASE authdb TO auth_user;

-- member-service 用データベースとユーザー
CREATE DATABASE memberdb;
CREATE USER member_user WITH PASSWORD 'member_password';
ALTER ROLE member_user WITH CREATEDB;
GRANT ALL PRIVILEGES ON DATABASE memberdb TO member_user;

-- psql -U postgres で接続後、以下で詳細設定
\c authdb
GRANT ALL ON SCHEMA public TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO auth_user;

\c memberdb
GRANT ALL ON SCHEMA public TO member_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO member_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO member_user;
```

**実行**（既に `docker-compose up -d` を実行済みなら自動実行）:
```bash
docker-compose down  # 一度止めて再起動
docker-compose up -d
```

確認:
```bash
docker exec -it ticketsystem-postgres psql -U postgres -l
# authdb と memberdb が表示されるか確認
```

---

## Step 3: Pom.xml に PostgreSQL ドライバーを追加

### auth-service

**ファイル**: `backend\auth-service\pom.xml`

H2 の dependency をコメントアウト・削除し、PostgreSQL ドライバーを追加:

```xml
<!-- H2 (削除または scope を test に変更) -->
<!-- <dependency>
  <groupId>com.h2database</groupId>
  <artifactId>h2</artifactId>
  <scope>runtime</scope>
</dependency> -->

<!-- PostgreSQL -->
<dependency>
  <groupId>org.postgresql</groupId>
  <artifactId>postgresql</artifactId>
  <scope>runtime</scope>
</dependency>
```

### member-service

**ファイル**: `backend\member-service\pom.xml`

同様に H2 をコメントアウト・削除し、PostgreSQL を追加します。

---

## Step 4: application.yml を PostgreSQL に更新

### auth-service

**ファイル**: `backend\auth-service\src\main\resources\application.yml`

```yaml
server:
  port: 8081

spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/authdb
    username: auth_user
    password: auth_password
    driverClassName: org.postgresql.Driver
  jpa:
    hibernate:
      ddl-auto: update
    database-platform: org.hibernate.dialect.PostgreSQLDialect
    properties:
      hibernate:
        format_sql: true

app:
  jwt:
    issuer: oshikatsu-auth
    secret: "dev-secret-change-me-dev-secret-change-me"
    expiresSeconds: 3600
  cors:
    allowedOrigins: "http://localhost:5173"
```

### member-service

**ファイル**: `backend\member-service\src\main\resources\application.yml`

```yaml
server:
  port: 8082

spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/memberdb
    username: member_user
    password: member_password
    driverClassName: org.postgresql.Driver
  jpa:
    hibernate:
      ddl-auto: update
    database-platform: org.hibernate.dialect.PostgreSQLDialect
    properties:
      hibernate:
        format_sql: true

app:
  jwt:
    issuer: oshikatsu-auth
    secret: "dev-secret-change-me-dev-secret-change-me"
  cors:
    allowedOrigins:
      - "http://localhost:5173"
```

---

## Step 5: Maven キャッシュをクリア & ビルド

古いビルドキャッシュをクリアして再ビルド:

```bash
cd backend/auth-service
mvn clean package -DskipTests

cd ../member-service
mvn clean package -DskipTests
```

---

## Step 6: サービスの起動

### ターミナル1: auth-service
```bash
cd backend/auth-service
mvn spring-boot:run
```

### ターミナル2: member-service
```bash
cd backend/member-service
mvn spring-boot:run
```

### ターミナル3: フロントエンド
```bash
cd frontend
npm run dev
```

確認 (各サービスのコンソールに `Started AuthServiceApplication` などのメッセージが出たら成功):
- auth-service: http://localhost:8081
- member-service: http://localhost:8082
- frontend: http://localhost:5173

---

## Step 7: 動作確認

### 1. サイン アップ / ログイン テスト

```bash
# ユーザー登録
curl -X POST http://localhost:8081/api/auth/signup \
  -H "Content-Type: application/json" \
  -d '{"email": "testuser@example.com", "password": "testpass123"}'

# ログイン
curl -X POST http://localhost:8081/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email": "testuser@example.com", "password": "testpass123"}'
```

レスポンス例:
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "user": {
    "userId": "...",
    "email": "testuser@example.com"
  }
}
```

### 2. プロファイル取得テスト

`accessToken` を使用して member-service にアクセス:

```bash
curl -X GET http://localhost:8082/api/me \
  -H "Authorization: Bearer <accessToken>"
```

---

## Step 8: PostgreSQL の確認（オプション）

psql コマンドで直接データベースを確認:

```bash
docker exec -it ticketsystem-postgres psql -U auth_user -d authdb

# テーブル一覧表示
\dt

# user_account テーブルの内容確認
SELECT * FROM user_account;

# 終了
\q
```

---

## トラブルシューティング

### PostgreSQL コンテナが起動しない
```bash
docker-compose logs postgres
# エラーメッセージを確認
```

### 接続エラー (`Connection refused`)
- PostgreSQL コンテナが起動しているか確認: `docker ps`
- ファイアウォール設定で `:5432` をブロックしていないか確認

### テーブルが作成されない
- `ddl-auto: update` が設定されているか確認
- サービスのログで Hibernate の初期化メッセージを確認

### 既存のインメモリデータが必要な場合

現在 H2 で走っているデータをエクスポートし、PostgreSQL にインポート:

```bash
# H2 を起動している場合、H2 console でエクスポート
http://localhost:8081/h2-console

# CSV としてエクスポート後、psql でインポート
```

---

## 環境変数化（本番向け・オプション）

本番環境では以下を環境変数で管理:

```bash
# .env ファイル（チェックインしない）
POSTGRES_USER=auth_user
POSTGRES_PASSWORD=auth_password
DATABASE_URL=jdbc:postgresql://postgres:5432/authdb

# docker-compose.yml で参照
environment:
  POSTGRES_USER: ${POSTGRES_USER}
  POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
```

spring-boot では以下で参照:
```yaml
spring:
  datasource:
    url: ${DATABASE_URL}
    username: ${POSTGRES_USER}
    password: ${POSTGRES_PASSWORD}
```

---

## まとめ

1. ✅ `docker-compose.yml` 作成 → Postgres 起動
2. ✅ `init-scripts/01-init.sql` で DB・ユーザー作成
3. ✅ `pom.xml` に PostgreSQL ドライバー追加
4. ✅ `application.yml` を更新
5. ✅ Maven キャッシュクリア & ビルド
6. ✅ サービス起動 & 動作確認

これで開発環境が Postgres ベースに整いました！
