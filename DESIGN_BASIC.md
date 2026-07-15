# 推し活チケットシステム - 基本設計書

## 1. システム概要

推し活チケットシステムは、ファンがコンサートやイベントのチケットを予約・購入・管理できるWebサービスです。個人開発から始まるが、マイクロサービスアーキテクチャで設計し、スケール可能な構造とします。

### 目指すもの
- ユーザーがチケットを簡単に予約・購入できる
- 推し活（推しの活動応援）を楽しく管理できる
- 将来的にクレジット決済・清算機能を追加可能

---

## 2. 全体アーキテクチャ

```
┌─────────────────────────────────────────────────────────┐
│                      Frontend (React)                    │
│                    (port 5173)                           │
└──────────┬──────────────────────────┬────────────────────┘
           │                          │
    ┌──────▼──────┐            ┌──────▼──────┐
    │ Auth API    │            │ Ticket API  │
    │ (port 8081) │            │ (port 8082) │
    └─────────────┘            └─────────────┘
         │                           │
    ┌────▼──────────┐        ┌──────▼─────────┐
    │ Auth Service  │        │ Ticket Service │
    │ - JWT発行     │        │ - チケット管理 │
    │ - ユーザー認証│        │ - 予約・購入   │
    └───────────────┘        └────────────────┘
         │                           │
    ┌────▼──────────────┐    ┌────▼──────────────┐
    │ AuthDB(PostgreSQL)│    │TicketDB(PostgreSQL)
    │ localhost:5432    │    │ localhost:5432
    └───────────────────┘    └───────────────────┘

※ 将来的に Payment Service, Settlement Service を追加
```

### マイクロサービス分割の考え方
- **Auth Service**: ユーザー認証・認可 → JWT発行
- **Ticket Service**: チケット・イベント・予約・購入ロジック
- **Member Service**: ユーザープロファイル管理（現在の概念）
- **Payment Service** (将来): 決済処理
- **Settlement Service** (将来): クレジット清算

---

## 3. 機能要件（フェーズ1: MVP）

### 3.1 認証・ユーザー管理
- **ユーザー登録** (SignUp)
  - メールアドレス・パスワードで登録
  - 登録時にユーザープロファイル作成
  
- **ログイン** (Login)
  - メール・パスワード認証
  - JWT トークン発行（HS256）
  - トークン有効期限: 1時間

- **ユーザープロファイル管理**
  - ニックネーム、推し（推しメンバー名）の設定
  - プロフィール画像（URL）
  - 推し活歴、フォローしているファン層の設定

### 3.2 イベント・チケット管理
- **イベント一覧表示**
  - イベント名、開催日時、アーティスト名、会場
  - チケット残数、価格表示
  - 開催前・開催中・終了のステータス

- **チケット詳細表示**
  - チケット種別（一般・ファンクラブ会員・VIP等）
  - 購入可能数、残数
  - 購入規約・キャンセル規約

- **チケット予約・購入**
  - ユーザーが指定数量を予約
  - 予約状態管理（予約中→確定→キャンセル）
  - 在庫管理（重複購入防止）

### 3.3 マイユーザー機能
- **マイページ**
  - 自身のプロファイル表示
  - 購入済みチケット一覧
  - 推し活履歴・統計

---

## 4. データモデル（フェーズ1）

### 4.1 User テーブル (auth-service)
```
id (UUID or Long)
email (String, UNIQUE)
password_hash (String)
nickname (String)
created_at (Timestamp)
updated_at (Timestamp)
```

### 4.2 UserProfile テーブル (member-service)
```
id (UUID or Long)
user_id (FK → User)
favorite_member_name (String)     # 推し
bio (Text)                         # 自己紹介
profile_image_url (String)
fan_level (String)                 # ファンレベル: BRONZE/SILVER/GOLD
created_at (Timestamp)
updated_at (Timestamp)
```

### 4.3 Event テーブル (ticket-service)
```
id (UUID or Long)
name (String)
artist_name (String)
description (Text)
venue (String)
event_date (Timestamp)
status (String)                   # UPCOMING/ONGOING/CLOSED
created_at (Timestamp)
updated_at (Timestamp)
```

### 4.4 TicketType テーブル (ticket-service)
```
id (UUID or Long)
event_id (FK → Event)
type_name (String)                # e.g. "一般", "VIP"
price (Integer)                   # 価格（円）
max_quantity (Integer)            # 最大販売数
sold_quantity (Integer)           # 販売済み数
status (String)                   # AVAILABLE/SOLD_OUT
created_at (Timestamp)
updated_at (Timestamp)
```

### 4.5 Reservation テーブル (ticket-service)
```
id (UUID or Long)
user_id (FK → User)
ticket_type_id (FK → TicketType)
quantity (Integer)
status (String)                   # RESERVED/CONFIRMED/CANCELLED
reserved_at (Timestamp)
confirmed_at (Timestamp)
cancelled_at (Timestamp)
expires_at (Timestamp)            # 予約有効期限（10分程度）
```

---

## 5. API仕様（ハイレベル）

### 5.1 Auth Service (`/api/auth`)

#### POST /api/auth/signup
**リクエスト:**
```json
{
  "email": "user@example.com",
  "password": "password123"
}
```
**レスポンス:**
```json
{
  "userId": "uuid-xxx",
  "email": "user@example.com",
  "message": "User registered successfully"
}
```

#### POST /api/auth/login
**リクエスト:**
```json
{
  "email": "user@example.com",
  "password": "password123"
}
```
**レスポンス:**
```json
{
  "accessToken": "eyJhbGc...",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "user": {
    "userId": "uuid-xxx",
    "email": "user@example.com"
  }
}
```

### 5.2 Member Service (`/api/me`)

#### GET /api/me
**ヘッダー:** `Authorization: Bearer <accessToken>`

**レスポンス:**
```json
{
  "userId": "uuid-xxx",
  "email": "user@example.com",
  "nickname": "推し活太郎",
  "favoriteMemberName": "〇〇",
  "bio": "推し活歴3年",
  "profileImageUrl": "https://...",
  "fanLevel": "GOLD",
  "createdAt": "2024-01-01T00:00:00Z"
}
```

#### PUT /api/me
**ヘッダー:** `Authorization: Bearer <accessToken>`

**リクエスト:**
```json
{
  "nickname": "推し活太郎",
  "favoriteMemberName": "〇〇",
  "bio": "推し活歴3年です",
  "fanLevel": "GOLD"
}
```

### 5.3 Ticket Service (`/api/tickets`) [フェーズ2で実装予定]

#### GET /api/tickets/events
イベント一覧取得

#### GET /api/tickets/events/{eventId}
イベント詳細取得

#### POST /api/tickets/reservations
チケット予約

#### GET /api/tickets/reservations
自分の予約一覧

---

## 6. 技術スタック

| レイヤー | 技術 |
|---------|------|
| **Frontend** | React 18 + Vite |
| **Backend Framework** | Spring Boot 3.3.4 |
| **Java Version** | Java 17 |
| **認証** | JWT (HS256) |
| **Database** | PostgreSQL (開発・本番共通) |
| **Shared Component** | backend/component (ErrorInfo, Userbean) |

### ポート管理
- Frontend: 5173
- Auth Service: 8081
- Ticket Service: 8082 (予定)
- Member Service: 8082 (現在) ← 統合または分離を検討

---

## 7. 認証フロー

```
1. [Client] SignUp/Login リクエスト
           ↓
2. [Auth Service] パスワード検証 → JWT発行
           ↓
3. [Client] localStorage に accessToken 保存
           ↓
4. [Client] Authorization ヘッダーで Ticket/Member Service にリクエスト
           ↓
5. [Service] JwtAuthFilter で署名検証 → userId抽出
           ↓
6. [Service] SecurityContext に認証情報をセット → ビジネスロジック実行
```

---

## 8. データフロー（チケット予約の例）

```
[Client]
   ↓ (1) チケット情報要求
   ↓
[Ticket Service] イベント・チケット情報取得
   ↓ (2) チケット在庫確認
   ↓
   ↓ (3) 予約データ保存
   ↓
[TicketDB] 在庫・予約テーブル更新
   ↓ (4) 予約確認レスポンス
   ↓
[Client] ユーザーに確認画面表示
```

---

## 9. セキュリティ考慮事項

- **JWT署名**: HS256で署名（同じシークレットを全サービスで共有）
- **CORS設定**: Frontend の localhost:5173 のみを許可
- **パスワード**: bcrypt でハッシュ化
- **HTTPS**: 本番環境では必須
- **トークン有効期限**: 短命（1時間）でリフレッシュトークンは後で実装

---

## 10. 将来の拡張（フェーズ2以降）

### 10.1 クレジット決済・清算機能

```
新規サービス構成:

Payment Service (port 8083)
├─ 決済リクエスト受け取り
├─ 外部決済API（Stripe/Squareなど）と連携
└─ 決済結果を他サービスに通知

Settlement Service (port 8084)
├─ ユーザーのクレジット管理
├─ チケット購入時のクレジット加算・使用
└─ 月次清算・請求機能
```

### 10.2 フェーズ2新機能候補
- ユーザー間のチケット譲渡
- チケットのグループ購入
- ファンコミュニティ機能
- 推し活統計・分析ダッシュボード
- 通知機能（イベント開始前など）
- メール配信

---

## 11. 開発工程（推奨）

### フェーズ1（MVP）: 認証 + チケット管理
- [ ] Auth Service 完成（署名機能は一部重複可）
- [ ] Member Service 完成
- [ ] Ticket Service 実装（イベント一覧・詳細・予約）
- [ ] Frontend（ログイン・マイページ・チケット一覧）
- [ ] E2E テスト・動作確認

### フェーズ2: 決済機能
- [ ] Payment Service 実装
- [ ] Settlement Service 実装
- [ ] 外部API連携テスト
- [ ] 清算処理フロー

### フェーズ3: 高度な機能
- [ ] チケット譲渡
- [ ] コミュニティ機能
- [ ] 通知・メール

---

## 12. 現状との対応

| 現在の実装 | 設計上の位置付け |
|-----------|-----------------|
| auth-service | Auth Service ✓ |
| member-service | Member Service ✓ |
| component/ | 共有コンポーネント ✓ |
| frontend | Frontend ✓ |

**次のステップ**: Ticket Service を新規作成し、チケット・イベント・予約機能を実装

---

## 13. ローカル開発環境セットアップ

```bash
# ターミナル1: Auth Service
cd backend/auth-service
mvn spring-boot:run

# ターミナル2: Member Service
cd backend/member-service
mvn spring-boot:run

# ターミナル3: Ticket Service [フェーズ2]
cd backend/ticket-service
mvn spring-boot:run

# ターミナル4: Frontend
cd frontend
npm run dev
```

ブラウザで `http://localhost:5173` にアクセス

---

## 14. 今後の検討項目

- **ファイルアップロード**: プロフィール画像・チケットQRコード生成
- **リアルタイム通知**: WebSocket or Server-Sent Events
- **チケット流通管理**: チケット譲渡・リセール
- **多言語対応**: i18n設定
- **監査ログ**: ユーザー操作履歴の追跡

---

**作成日**: 2026年6月26日  
**バージョン**: 1.0 (基本設計)
