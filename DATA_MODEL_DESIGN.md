# データモデル詳細設計書

## 1. 設計の基本方針

### 1.1 データベース選定：PostgreSQL

**採用理由:**
- **開発・本番環境の統一**: H2 のインメモリDBだと開発環境での挙動が本番と異なるため、設計段階からPostgreSQLで統一
- **ACID特性の完全保証**: チケット在庫管理は競合更新が多いため、強い一貫性が必須（H2だと楽観的ロックのみで対応が限定的）
- **JSON型サポート**: 将来のプロフィール拡張（カスタムフィールド等）を容易に
- **Full-Text Search**: チケット検索機能の拡張性
- **スケーラビリティ**: レプリケーション・シャーディング対応が容易
- **個人開発でも運用コスト小**: Docker化簡単、セットアップシンプル

---

## 2. 設計原則：データ整合性・正規化・運用性

### 2.0 重点方針

本設計は以下の原則に従う：

1. **データ一貫性**
   - 参照テーブル（正規化形）と集計テーブル（キャッシュ/非正規化）を分離明記
   - 集計テーブルの更新トリガ・バッチ処理を明示
   - 監査ログで重要な変更を記録

2. **正規化（3NF以上）**
   - 冗長カラムは最小限（キャッシュは明記）
   - 外部キー参照を明確化
   - Stripe等外部システム責務は完全委譲

3. **拡張性**
   - JSONB で将来属性に対応
   - CHECK 制約で将来の値追加コストを抑制
   - status 値は独立したスキーム

4. **運用性**
   - 楽観的ロック(`version`)で競合対策
   - ON DELETE ルールで削除時の整合性を保証
   - 論理削除で監査履歴保持

5. **ビジネスルール**
   - キャンセル期限、返金期限を明記
   - 在庫超過チェックを DB 制約で実装
   - 支払いステータスの状態遷移を正確に定義

---

## 3. サービス別データベース設計

各マイクロサービスが独立したPostgreSQLスキーマ・または別DBを持つことで、**サービス間の密結合を防止**

```
PostgreSQL Server (localhost:5432)
├── authdb (Auth Service用)
├── memberdb (Member Service用)
└── ticketdb (Ticket Service用)
```

### 理由
- **独立性**: あるサービスのデータベース障害が他のサービスに波及しない
- **スケーリング**: 必要に応じて個別にレプリケーション・シャーディング可能
- **マイグレーション容易**: サービスごとに異なるスキーマバージョン管理ができる

---

## 3. 各サービスのデータモデル詳細

---

## 3.1 Auth Service - `authdb`

### テーブル1: `users`
ユーザーの基本情報と認証情報を管理

  ```sql
  CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE', 'INACTIVE', 'DELETED')),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at TIMESTAMP
  );

  CREATE INDEX idx_users_email ON users(email);
  CREATE INDEX idx_users_uuid ON users(uuid);
  CREATE INDEX idx_users_status ON users(status);
  ```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | 内部シーケンシャルID | DBのパフォーマンス（特にJOIN時）、自動採番の効率性 |
| uuid | UUID | 外部公開ID | API応答で無作為なID返却、スケーリング時のシャーディングに有利 |
| email | VARCHAR(255) | ユーザーメールアドレス | ユニーク制約で重複登録防止、認証キー |
| password_hash | VARCHAR(255) | bcryptハッシュ化パスワード | セキュリティ要件 |
| status | VARCHAR(50) | ユーザーステータス | 論理削除対応、ユーザーの一時停止機能対応 |
| created_at | TIMESTAMP | 作成日時 | 監査ログ、ユーザー取得レスポンス |
| updated_at | TIMESTAMP | 更新日時 | キャッシュ有効性判定、同時実行制御 |
| deleted_at | TIMESTAMP | 削除日時 | 論理削除マーク（`status='DELETED'`時に値入力） |

**インデックス設計:**
- `email`: ログイン時の検索が頻繁 → B-tree (デフォルト)
- `uuid`: API経由の検索が増える → B-tree
- `status`: ユーザーフィルタリング → B-tree

**設計意図:**
- UUID を分離することで、内部的なシーケンシャルIDの採番を隠蔽し、スケーリング後のID管理が容易
- 論理削除 (`deleted_at`) で削除履歴を保持（監査・復旧可能）
- `status` で一時的なアクティベーション状態管理

---

### テーブル2: `refresh_tokens` (将来実装)

```sql
CREATE TABLE refresh_tokens (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  token_hash VARCHAR(255) NOT NULL UNIQUE,
  expires_at TIMESTAMP NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  revoked_at TIMESTAMP
);

CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens(user_id);
CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens(expires_at);
```

**理由:**
- 現在はアクセストークンのみだが、セッション延長やログアウト機能追加時に必要
- `token_hash` で実トークンをDBに保存しない（セキュリティ）

---

### テーブル3: `password_resets` - パスワードリセット機能

```sql
CREATE TABLE password_resets (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  token_hash VARCHAR(255) NOT NULL UNIQUE,
  expires_at TIMESTAMP NOT NULL,
  used_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_password_resets_user_id ON password_resets(user_id);
CREATE INDEX idx_password_resets_expires_at ON password_resets(expires_at);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | リセット要求ID | DB管理 |
| user_id | BIGINT | ユーザーID（FK） | どのユーザーのリセットか |
| token_hash | VARCHAR(255) | リセットトークンハッシュ | 実トークンをDBに保存しない（セキュリティ） |
| expires_at | TIMESTAMP | トークン有効期限 | メール送信後24時間有効など |
| used_at | TIMESTAMP | 使用日時 | リセット済みか判定、多重使用防止 |
| created_at | TIMESTAMP | 作成日時 | 監査ログ |

**設計意図:**
- `token_hash` でセキュリティを確保（メールに平文トークン送信、DBにはハッシュ保存）
- `used_at` で一度のリセットのみ許可
- FK は ON DELETE CASCADE で、ユーザー削除時に自動削除

---

### テーブル4: `email_verifications` - メール認証フロー

```sql
CREATE TABLE email_verifications (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  email VARCHAR(255) NOT NULL,
  token_hash VARCHAR(255) NOT NULL UNIQUE,
  status VARCHAR(50) NOT NULL DEFAULT 'PENDING' 
    CHECK(status IN ('PENDING', 'VERIFIED', 'EXPIRED')),
  expires_at TIMESTAMP NOT NULL,
  verified_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_email_verifications_user_id ON email_verifications(user_id);
CREATE INDEX idx_email_verifications_email ON email_verifications(email);
CREATE INDEX idx_email_verifications_status ON email_verifications(status);
CREATE INDEX idx_email_verifications_expires_at ON email_verifications(expires_at);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | 検証ID | DB管理 |
| user_id | BIGINT | ユーザーID（FK） | 対象ユーザー |
| email | VARCHAR(255) | 検証対象メールアドレス | 変更時は新しいメールアドレスを検証 |
| token_hash | VARCHAR(255) | 検証トークンハッシュ | メール送信時の確認用トークン |
| status | VARCHAR(50) | 検証ステータス | PENDING→VERIFIED or EXPIRED |
| expires_at | TIMESTAMP | トークン有効期限 | 通常72時間 |
| verified_at | TIMESTAMP | 検証完了日時 | 検証済みか判定 |
| created_at | TIMESTAMP | 作成日時 | 監査ログ |

**設計意図:**
- 新規登録時、メール変更時に検証フロー
- `status` で検証状況を追跡
- `expires_at` で期限切れ自動削除対応可能
- 複数のメール検証要求に対応（例：変更途中に別のメール変更要求）

---

### テーブル5: `device_tokens` - iOS/Android Push通知用デバイストークン

```sql
CREATE TABLE device_tokens (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  device_token VARCHAR(500) NOT NULL UNIQUE,
  device_type VARCHAR(50) NOT NULL CHECK(device_type IN ('iOS', 'Android')),
  device_name VARCHAR(255),
  is_active BOOLEAN NOT NULL DEFAULT true,
  last_used_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_device_tokens_user_id ON device_tokens(user_id);
CREATE INDEX idx_device_tokens_is_active ON device_tokens(is_active);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | トークンID | DB管理 |
| user_id | BIGINT | ユーザーID（FK） | どのユーザーのデバイスか |
| device_token | VARCHAR(500) | APNs/FCM トークン | iOS/Android から取得した実トークン |
| device_type | VARCHAR(50) | デバイス種別 | iOS or Android で異なるAPI使用 |
| device_name | VARCHAR(255) | デバイス名 | ユーザーが識別用（例："iPhone 13") |
| is_active | BOOLEAN | 有効フラグ | ユーザーが無効にしたデバイスを除外 |
| last_used_at | TIMESTAMP | 最後の通知送信日 | デバイス有効性判定、古いトークン削除判定用 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**ユニーク制約:**
- `device_token`: デバイスとトークンの1対1対応

**設計意図:**
- 複数デバイスでのログイン対応
- デバイストークン無効化時に自動削除またはis_active=falseにしてリトライ可能
- `last_used_at` で30日以上更新されないトークンは削除対象

---

### テーブル6: `user_blocks` - ユーザーブロック/削除管理

```sql
CREATE TABLE user_blocks (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
  blocked_reason TEXT,
  status VARCHAR(50) NOT NULL DEFAULT 'BLOCKED' 
    CHECK(status IN ('BLOCKED', 'UNBLOCKED', 'DELETED')),
  blocked_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
  blocked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  unblocked_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_user_blocks_user_id ON user_blocks(user_id);
CREATE INDEX idx_user_blocks_status ON user_blocks(status);
CREATE INDEX idx_user_blocks_blocked_at ON user_blocks(blocked_at);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | ブロック記録ID | DB管理 |
| user_id | BIGINT | ユーザーID（FK） | ブロック対象ユーザー |
| blocked_reason | TEXT | ブロック理由 | 不正行為、規約違反等 |
| status | VARCHAR(50) | ステータス | BLOCKED（進行中）/ UNBLOCKED（解除）/ DELETED（完全削除） |
| blocked_by | BIGINT | ブロック実行者ID（FK） | 管理者ID、NULL=システム自動ブロック |
| blocked_at | TIMESTAMP | ブロック実行日時 | 監査ログ |
| unblocked_at | TIMESTAMP | 解除日時 | status='UNBLOCKED'時に設定 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**FK設計:**
- `user_id` ON DELETE RESTRICT: ユーザーを削除する際、ブロック記録が存在すれば削除禁止（監査目的）
- `blocked_by` ON DELETE SET NULL: 管理者削除時も記録は保持

**設計意図:**
- ブロック履歴を完全に保持（監査・規約遵守）
- `status='DELETED'` で完全削除フロー対応
- ブロック理由を記録してサポート対応に活用

---

### テーブル7: `rate_limit_logs` - レート制限ログ（DDoS対策）

```sql
CREATE TABLE rate_limit_logs (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT,
  ip_address VARCHAR(45) NOT NULL,
  endpoint VARCHAR(255) NOT NULL,
  request_count INT NOT NULL DEFAULT 1,
  window_start TIMESTAMP NOT NULL,
  window_end TIMESTAMP NOT NULL,
  is_limited BOOLEAN NOT NULL DEFAULT false,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_rate_limit_logs_user_id ON rate_limit_logs(user_id);
CREATE INDEX idx_rate_limit_logs_ip_address ON rate_limit_logs(ip_address);
CREATE INDEX idx_rate_limit_logs_endpoint ON rate_limit_logs(endpoint);
CREATE INDEX idx_rate_limit_logs_window_end ON rate_limit_logs(window_end);
CREATE INDEX idx_rate_limit_logs_is_limited ON rate_limit_logs(is_limited);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | ログID | DB管理 |
| user_id | BIGINT | ユーザーID | 認証済みユーザーの場合のみ（NULL許可） |
| ip_address | VARCHAR(45) | 送信元IPアドレス | IPv6対応（最大45文字） |
| endpoint | VARCHAR(255) | API エンドポイント | どのエンドポイントへのアクセスか |
| request_count | INT | リクエスト数 | 時間ウィンドウ内での回数 |
| window_start | TIMESTAMP | 時間ウィンドウ開始 | 例：分単位でのウィンドウ |
| window_end | TIMESTAMP | 時間ウィンドウ終了 | window_end 後は新しいウィンドウを作成 |
| is_limited | BOOLEAN | 制限フラグ | true=リクエスト拒否状態 |
| created_at | TIMESTAMP | 作成日時 | ログ記録時刻 |

**設計意図:**
- 認証済み＆未認証ユーザーの両方に対応（user_id は NULL許可）
- IP単位とユーザー単位の両方で制限可能
- ウィンドウ式（Sliding Window）で柔軟に制限
- 時系列クエリが多いため `window_end` にインデックス
- ログは定期削除対象（30日以上前のログは不要）

**制限ロジック例:**
```
- 認証済みユーザー: 1分間に100リクエスト
- 未認証ユーザー: 1分間に20リクエスト
- IP単位: 1分間に1000リクエスト（DDoS検知）
```

---

### テーブル8: `app_versions` - アプリバージョン確認（強制更新対応）

```sql
CREATE TABLE app_versions (
  id BIGSERIAL PRIMARY KEY,
  version VARCHAR(20) NOT NULL UNIQUE,
  platform VARCHAR(50) NOT NULL CHECK(platform IN ('iOS', 'Android', 'Web')),
  is_required BOOLEAN NOT NULL DEFAULT false,
  release_notes TEXT,
  min_version VARCHAR(20),
  released_at TIMESTAMP NOT NULL,
  deprecated_at TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_app_versions_platform ON app_versions(platform);
CREATE INDEX idx_app_versions_released_at ON app_versions(released_at);
CREATE INDEX idx_app_versions_is_required ON app_versions(is_required);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | バージョンID | DB管理 |
| version | VARCHAR(20) | バージョン番号 | "1.0.0", "1.2.3" 等 |
| platform | VARCHAR(50) | プラットフォーム | iOS, Android, Web |
| is_required | BOOLEAN | 強制更新フラグ | true=アプリ使用不可、false=任意 |
| release_notes | TEXT | リリースノート | マークダウン形式で機能追加・修正内容 |
| min_version | VARCHAR(20) | 最小要件OS | iOS 13.0、Android 8.0 等 |
| released_at | TIMESTAMP | リリース日時 | App Store 承認日 |
| deprecated_at | TIMESTAMP | 廃止日時 | サポート終了日 |
| created_at | TIMESTAMP | 作成日時 | 監査ログ |

**ユニーク制約:**
- `version`: 同じバージョンは1件のみ

**設計意図:**
- クライアントがバージョンチェック時に `is_required=true` なら強制更新促促す
- `min_version` で OS 互換性チェック（例：iOS 13.0未満は非対応）
- `deprecated_at` でサポート期限を管理
- プラットフォーム別に異なるバージョンツリーを管理

---

## 3.2 Member Service - `memberdb`

### テーブル1: `user_profiles`
ユーザーの推し活情報・プロフィール情報を管理

```sql
CREATE TABLE user_profiles (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT NOT NULL UNIQUE,
  nickname VARCHAR(100),
  favorite_member_name VARCHAR(100),
  bio TEXT,
  profile_image_url VARCHAR(500),
  fan_level VARCHAR(50) NOT NULL DEFAULT 'BRONZE' 
    CHECK(fan_level IN ('BRONZE', 'SILVER', 'GOLD', 'PLATINUM')),
  fan_level_updated_at TIMESTAMP,
  fanbase_category VARCHAR(100),
  total_spent_amount INT NOT NULL DEFAULT 0,
  ticket_count INT NOT NULL DEFAULT 0,
  version BIGINT NOT NULL DEFAULT 1,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_user_profiles_user_id ON user_profiles(user_id);
CREATE INDEX idx_user_profiles_fan_level ON user_profiles(fan_level);
CREATE INDEX idx_user_profiles_total_spent_amount ON user_profiles(total_spent_amount);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | プロファイルID | テーブル管理 |
| user_id | BIGINT | Auth ServiceのユーザーID参照 | サービス間連携 |
| nickname | VARCHAR(100) | ユーザーのニックネーム | 表示用、ユーザーカスタマイズ |
| favorite_member_name | VARCHAR(100) | 推しメンバー名 | 推し活システムの中核情報 |
| bio | TEXT | 自己紹介 | ユーザーの個性表現 |
| profile_image_url | VARCHAR(500) | プロフィール画像URL | 画像ファイルではなくURLで管理（スケーラビリティ） |
| fan_level | VARCHAR(50) | ファンレベル | 購入履歴に基づく自動昇格・プロモーション対象判定 |
| fan_level_updated_at | TIMESTAMP | ファンレベル更新日時 | **追加**：昇格日時追跡 |
| fanbase_category | VARCHAR(100) | ファンコミュニティ | 将来のグループ購入・コミュニティ機能向け |
| total_spent_amount | INT | 累計支出額（円） | **改善**：DECIMAL→INT（円単位）、⚠️ **キャッシュ値** |
| ticket_count | INT | 購入チケット数 | **改善**：NOT NULL、⚠️ **キャッシュ値** |
| version | BIGINT | 楽観的ロック版 | **追加**：プロフィール更新時の競合検知 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**⚠️ 重要：total_spent_amount と ticket_count はキャッシュ**

正規化テーブルは `paymentdb.orders` と `ticketdb.reservations`：

```sql
-- 正確な支出額を計算（正規化テーブルから）
SELECT COALESCE(SUM(o.total_price), 0) as actual_spent
FROM orders o
WHERE o.user_id = ? AND o.status IN ('PAID', 'SHIPPED', 'DELIVERED');

-- ファンレベル自動昇格ロジック
CASE 
  WHEN total_spent_amount >= 500000 THEN 'PLATINUM'  -- 50万円以上
  WHEN total_spent_amount >= 100000 THEN 'GOLD'      -- 10万円以上
  WHEN total_spent_amount >= 30000 THEN 'SILVER'     -- 3万円以上
  ELSE 'BRONZE'
END
```

**⚠️ キャッシュ同期戦略：**

支払い確定時（Payment Service → Member Service 非同期通知）
```
1. orders テーブルに新規レコード INSERT
2. 非同期メッセージキュー（RabbitMQ/Kafka）でイベント送信
3. Member Service が受信 → user_profiles 更新
   UPDATE user_profiles 
     SET total_spent_amount = total_spent_amount + ?,
         ticket_count = ticket_count + ?,
         fan_level = (CASE WHEN new_total >= ... THEN ... END),
         version = version + 1,
         updated_at = NOW()
     WHERE user_id = ? AND version = ?;
```

**設計意図:**
- ✅ `version` **追加**：プロフィール編集時の競合検知
- ✅ `fan_level_updated_at` **追加**：昇格日時追跡→マーケティング分析に活用
- ✅ `INT` 型統一：決済金額と通貨を統一（円単位）
- ✅ `total_spent_amount`, `ticket_count` は **キャッシュ**：正規化テーブルは Payment Service 側
  - Member Service はステートレス（プロフィール情報のみ）
  - 一時的なデータ不整合を許容（数秒のラグ）
  - キャッシュ再計算バッチをスケジューラーで定期実行（整合性確保）

---

## 3.3 Ticket Service - `ticketdb`

### テーブル1: `events`
イベント情報（コンサート等）を管理

```sql
CREATE TABLE events (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  name VARCHAR(255) NOT NULL,
  artist_name VARCHAR(255) NOT NULL,
  description TEXT,
  venue VARCHAR(255) NOT NULL,
  event_date TIMESTAMP NOT NULL,
  event_end_date TIMESTAMP,
  status VARCHAR(50) NOT NULL DEFAULT 'UPCOMING' 
    CHECK(status IN ('UPCOMING', 'ONGOING', 'CLOSED', 'CANCELLED')),
  image_url VARCHAR(500),
  capacity INT NOT NULL,
  version BIGINT NOT NULL DEFAULT 1,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_events_event_date ON events(event_date);
CREATE INDEX idx_events_status ON events(status);
CREATE INDEX idx_events_artist_name ON events(artist_name);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | イベントID | DB内部管理 |
| uuid | UUID | 外部公開ID | API応答・キャンセレーション時の参照 |
| name | VARCHAR(255) | イベント名 | 検索・表示用 |
| artist_name | VARCHAR(255) | アーティスト名 | 検索・フィルタリング |
| description | TEXT | イベント詳細情報 | マークダウン対応想定 |
| venue | VARCHAR(255) | 会場情報 | 表示用 |
| event_date | TIMESTAMP | 開始日時 | 検索・ソート用 |
| event_end_date | TIMESTAMP | 終了日時 | ステータス自動更新判定 |
| status | VARCHAR(50) | イベントステータス | クエリフィルタリング |
| capacity | INT | 収容数 / チケット総数 | 在庫管理の上限 |
| version | BIGINT | 楽観的ロック版 | イベント更新時の競合検知 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**設計の改善点:**
- ✅ `reserved_count` **削除**：正規化のため、集計は `ticket_types.sold_quantity` の合算から計算
- ✅ `version` **追加**：楽観的ロックで更新競合に対応
- ℹ️ `reserved_count` 必要時は、ビューまたはアプリケーション層で計算

**集計計算：**
```sql
-- 残チケット数を求める
SELECT capacity - COALESCE(SUM(tt.sold_quantity), 0) AS available_tickets
FROM events e
LEFT JOIN ticket_types tt ON e.id = tt.event_id
WHERE e.id = ? AND tt.status = 'AVAILABLE';
```

---

### テーブル2: `ticket_types`
チケット種別（一般・VIP・ファンクラブ会員向け等）を管理

```sql
CREATE TABLE ticket_types (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  event_id BIGINT NOT NULL REFERENCES events(id) ON DELETE CASCADE,
  type_name VARCHAR(100) NOT NULL,
  description TEXT,
  price INT NOT NULL,
  max_quantity INT NOT NULL,
  sold_quantity INT NOT NULL DEFAULT 0,
  status VARCHAR(50) NOT NULL DEFAULT 'AVAILABLE' 
    CHECK(status IN ('AVAILABLE', 'SOLD_OUT', 'HIDDEN', 'CANCELLED')),
  sales_start_at TIMESTAMP,
  sales_end_at TIMESTAMP,
  version BIGINT NOT NULL DEFAULT 1,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT chk_quantities CHECK(sold_quantity >= 0 AND sold_quantity <= max_quantity)
);

CREATE INDEX idx_ticket_types_event_id ON ticket_types(event_id);
CREATE INDEX idx_ticket_types_status ON ticket_types(status);
CREATE INDEX idx_ticket_types_sales_period ON ticket_types(sales_start_at, sales_end_at);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | チケットタイプID | DB管理 |
| uuid | UUID | 外部公開ID | API用 |
| event_id | BIGINT | イベントID（FK） | 所属イベント管理 |
| type_name | VARCHAR(100) | チケット種別名 | 表示用（"一般", "VIP"等） |
| price | INT | 価格（円） | 計算用（DECIMAL ではなく INT で端数なし） |
| max_quantity | INT | 販売上限数 | 在庫上限 |
| sold_quantity | INT | 販売済み数 | ⚠️ **キャッシュ**（詳細は下記） |
| status | VARCHAR(50) | ステータス | 表示・販売可否判定 |
| sales_start_at | TIMESTAMP | 販売開始日時 | 事前販売期間管理 |
| sales_end_at | TIMESTAMP | 販売終了日時 | 当日即座に販売停止 |
| version | BIGINT | 楽観的ロック版 | 在庫更新時の競合検知 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**⚠️ 重要：sold_quantity はキャッシュ（正規化テーブルは reservations）**

リアルタイム在庫確認は以下のクエリで計算：
```sql
-- 確定予約済み枚数（正規化テーブルから）
SELECT COUNT(*) as confirmed_qty
FROM reservations
WHERE ticket_type_id = ? AND status IN ('CONFIRMED', 'USED');

-- 更新時の競合対策（楽観的ロック）
UPDATE ticket_types
  SET sold_quantity = sold_quantity + ?,
      version = version + 1
  WHERE id = ? AND version = ? AND (sold_quantity + ?) <= max_quantity;
```

**設計意図:**
- ✅ `version` **追加**：楽観的ロックで在庫更新時の競合検知
- ✅ `CHECK(sold_quantity >= 0 AND ...)` **強化**：不正な負数挿入を防止
- ✅ `sales_period` インデックス：販売期間クエリを高速化
- `sold_quantity` は **キャッシュ**：バッチ処理で定期的に `reservations` と同期

---

### テーブル3: `reservations`
チケット予約を管理（ユーザーの予約ステータス追跡用）

```sql
CREATE TABLE reservations (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  user_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL REFERENCES ticket_types(id) ON DELETE RESTRICT,
  quantity INT NOT NULL CHECK(quantity > 0),
  status VARCHAR(50) NOT NULL DEFAULT 'RESERVED' 
    CHECK(status IN ('RESERVED', 'CONFIRMED', 'CANCELLED', 'EXPIRED', 'USED')),
  reserved_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  confirmed_at TIMESTAMP,
  cancelled_at TIMESTAMP,
  used_at TIMESTAMP,
  cancellation_reason VARCHAR(255),
  cancellation_deadline TIMESTAMP NOT NULL,
  expires_at TIMESTAMP NOT NULL,
  total_price INT NOT NULL,
  version BIGINT NOT NULL DEFAULT 1,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_reservations_user_id ON reservations(user_id);
CREATE INDEX idx_reservations_ticket_type_id ON reservations(ticket_type_id);
CREATE INDEX idx_reservations_status ON reservations(status);
CREATE INDEX idx_reservations_expires_at ON reservations(expires_at);
CREATE INDEX idx_reservations_cancellation_deadline ON reservations(cancellation_deadline);
CREATE INDEX idx_reservations_uuid ON reservations(uuid);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | 予約ID | DB管理 |
| uuid | UUID | 外部公開ID | API・メール確認用 |
| user_id | BIGINT | ユーザーID | Auth Service の user_id と一致 |
| ticket_type_id | BIGINT | チケットタイプID（FK） | 予約対象チケット |
| quantity | INT | 購入枚数 | 合計金額計算用 |
| status | VARCHAR(50) | 予約ステータス | 状態遷移管理 |
| reserved_at | TIMESTAMP | 予約日時 | 履歴用 |
| confirmed_at | TIMESTAMP | 確定日時 | 決済完了日 |
| cancelled_at | TIMESTAMP | キャンセル日時 | キャンセル履歴 |
| used_at | TIMESTAMP | 使用日時 | **追加**：入場日（QR スキャン時刻） |
| cancellation_reason | VARCHAR(255) | キャンセル理由 | 統計・サポート用 |
| cancellation_deadline | TIMESTAMP | キャンセル不可期限 | **追加**：イベント7日前を想定 |
| expires_at | TIMESTAMP | 予約有効期限 | 決済期限（通常10分） |
| total_price | INT | 合計金額 | 履歴用（チケット価格変更後も金額保持） |
| version | BIGINT | 楽観的ロック版 | **追加**：キャンセル時の競合検知 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**⚠️ ステータス遷移（ビジネスルール）:**
```
RESERVED (予約中, 決済期限10分)
  ├─→ [決済完了時] CONFIRMED
  ├─→ [決済期限超過] EXPIRED（自動）
  └─→ [キャンセル/決済失敗] CANCELLED

CONFIRMED (確定済み)
  ├─→ [イベント当日, QRスキャン] USED
  ├─→ [キャンセル期限内に申請] CANCELLED ← cancellation_deadline > NOW()
  └─→ [キャンセル期限を過ぎた] ❌ キャンセル不可

EXPIRED / CANCELLED ← 最終状態（変更不可）
USED ← 最終状態（変更不可）
```

**設計意図:**
- ✅ `cancellation_deadline` **追加**：ビジネスルール「イベント7日前までキャンセル可」を実装
- ✅ `used_at` **追加**：入場管理（QRスキャン時刻） → analytics に活用
- ✅ `version` **追加**：キャンセル処理での競合検知（同時キャンセル防止）
- ✅ `status` に `USED` **追加**：完全なライフサイクル管理
- `user_id` は FK ではなく参照値 → Member Service との疎結合
- ℹ️ `expired_at` でスケジューラーが自動遷移処理を実行

**キャンセルロジック（DB制約）:**
```sql
-- キャンセル期限をチェック
UPDATE reservations
  SET status = 'CANCELLED', 
      cancelled_at = NOW(),
      version = version + 1
  WHERE id = ? 
    AND status = 'CONFIRMED' 
    AND cancellation_deadline > NOW()  -- 期限内
    AND version = ?  -- 楽観的ロック
  RETURNING *;
-- 0件 = キャンセル不可（期限切れまたは既に状態変更）
```

---

### テーブル4: `reservation_audit_logs`
監査ログ（将来の問題追跡用）

```sql
CREATE TABLE reservation_audit_logs (
  id BIGSERIAL PRIMARY KEY,
  reservation_id BIGINT NOT NULL REFERENCES reservations(id) ON DELETE CASCADE,
  action VARCHAR(50) NOT NULL,
  old_status VARCHAR(50),
  new_status VARCHAR(50),
  changed_by BIGINT,
  changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  notes TEXT
);

CREATE INDEX idx_audit_logs_reservation_id ON reservation_audit_logs(reservation_id);
CREATE INDEX idx_audit_logs_changed_at ON reservation_audit_logs(changed_at);
```

**設計意図:**
- 予約ステータス変更の完全な履歴 → 問題発生時の追跡・監査に必須

---

### テーブル5: `event_scrapings` - 推しDJ情報収集（スクレイピング管理）

```sql
CREATE TABLE event_scrapings (
  id BIGSERIAL PRIMARY KEY,
  event_id BIGINT NOT NULL REFERENCES events(id) ON DELETE CASCADE,
  external_source VARCHAR(255) NOT NULL,
  external_id VARCHAR(255) NOT NULL UNIQUE,
  artist_info JSONB,
  venue_info JSONB,
  lineup_info JSONB,
  ticket_price_info JSONB,
  scraped_at TIMESTAMP NOT NULL,
  sync_status VARCHAR(50) NOT NULL DEFAULT 'PENDING' 
    CHECK(sync_status IN ('PENDING', 'SYNCED', 'FAILED', 'MANUAL_VERIFIED')),
  error_message TEXT,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_event_scrapings_event_id ON event_scrapings(event_id);
CREATE INDEX idx_event_scrapings_external_id ON event_scrapings(external_id);
CREATE INDEX idx_event_scrapings_sync_status ON event_scrapings(sync_status);
CREATE INDEX idx_event_scrapings_external_source ON event_scrapings(external_source);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | スクレイピングID | DB管理 |
| event_id | BIGINT | イベントID（FK） | マッピング対象のイベント |
| external_source | VARCHAR(255) | スクレイピング元 | "ticketmaster", "eplus", "eventbrite" 等 |
| external_id | VARCHAR(255) | 外部システムでのID | スクレイピング元での一意識別子 |
| artist_info | JSONB | アーティスト情報 | { "name": "...", "bio": "...", "genres": [...] } |
| venue_info | JSONB | 会場情報 | { "name": "...", "capacity": 5000, "address": "..." } |
| lineup_info | JSONB | 出演者情報 | [ { "artist": "...", "start_time": "..." }, ... ] |
| ticket_price_info | JSONB | チケット価格情報 | { "VIP": 15000, "一般": 8000, ... } |
| scraped_at | TIMESTAMP | スクレイピング日時 | API取得時刻 |
| sync_status | VARCHAR(50) | 同期ステータス | PENDING→SYNCED or FAILED or MANUAL_VERIFIED |
| error_message | TEXT | エラーメッセージ | スクレイピング失敗時の理由 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ、同期再試行判定 |

**ユニーク制約:**
- `external_id`: 外部システムでの ID はユニーク

**設計意図:**
- JSONB型で柔軟にスクレイピング結果を格納（カラム追加不要）
- `sync_status` で同期処理の進行状況を追跡
- `MANUAL_VERIFIED` で管理者確認済みを記録（スクレイピング値と手動修正の区別）
- `error_message` で失敗原因を記録→次回スクレイピング改善に活用

---

### テーブル6: `qr_codes` - QRコード・チケット（オフライン対応）

```sql
CREATE TABLE qr_codes (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  reservation_id BIGINT NOT NULL REFERENCES reservations(id) ON DELETE CASCADE,
  qr_code_data TEXT NOT NULL UNIQUE,
  qr_code_image_url VARCHAR(500),
  status VARCHAR(50) NOT NULL DEFAULT 'ACTIVE' 
    CHECK(status IN ('ACTIVE', 'USED', 'REVOKED', 'EXPIRED')),
  used_at TIMESTAMP,
  used_by_admin BIGINT REFERENCES users(id) ON DELETE SET NULL,
  scan_count INT DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_qr_codes_reservation_id ON qr_codes(reservation_id);
CREATE INDEX idx_qr_codes_status ON qr_codes(status);
CREATE INDEX idx_qr_codes_qr_code_data ON qr_codes(qr_code_data);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | QRコードID | DB管理 |
| uuid | UUID | 外部公開ID | API応答用 |
| reservation_id | BIGINT | 予約ID（FK） | どの予約のチケットか |
| qr_code_data | TEXT | QRコード本体 | Base64エンコードの生データ、スキャン検証用 |
| qr_code_image_url | VARCHAR(500) | QRコード画像URL | フロントエンド表示用 |
| status | VARCHAR(50) | ステータス | ACTIVE→USED or REVOKED or EXPIRED |
| used_at | TIMESTAMP | 利用日時 | チケット使用（入場）日時 |
| used_by_admin | BIGINT | スキャン実行者ID | 会場スタッフID |
| scan_count | INT | スキャン回数 | 二重スキャン検知用 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**ユニーク制約:**
- `uuid`: 外部公開ID
- `qr_code_data`: QRコードデータ本体は重複不可

**FK設計:**
- `used_by_admin` ON DELETE SET NULL: 管理者削除時もスキャン記録は保持

**設計意図:**
- QRコード画像をCloudStorageに保存、URLで参照（DB軽量化）
- `scan_count > 1` で二重入場を検知
- `status='EXPIRED'` でイベント終了後に自動マーク
- `used_by_admin` でスキャン実行者を記録（不正スキャン追跡用）

---

## 4. クロスサービス参照設計

### Auth Service → Member Service

Auth Service は Member Service を呼ばないシンプル設計
（JWTの検証・発行のみ責務）

### Ticket Service ← Member Service

Ticket Service が予約確定時に、Member Service に以下を通知（非同期メッセージキューまたはHTTP POST）:
```
{
  "user_id": 123,
  "action": "purchase_ticket",
  "amount": 10000,
  "event_id": 456,
  "ticket_count": 2
}
```

Member Service が受け取り、`user_profiles.total_spent_amount` と `ticket_count` を更新

### 理由
- **非同期通信**: Ticket Service の予約が遅延しない
- **障害分離**: Member Service が落ちてもチケット販売は継続
- **スケーラビリティ**: メッセージキューで簡単に複数の購読者対応可能

---

## 5. 同時実行制御とロック戦略

### 5.1 チケット在庫の競合更新

**シナリオ:**
複数ユーザーが同時に同じチケットを予約 → 在庫超過の危険

**解決策:**

#### 方法1: DB レベルロック（推奨・シンプル）

```sql
BEGIN TRANSACTION;
  SELECT * FROM ticket_types WHERE id = ? FOR UPDATE;  -- 行ロック
  
  IF (max_quantity - sold_quantity >= requested_quantity) THEN
    INSERT INTO reservations (...) VALUES (...);
    UPDATE ticket_types SET sold_quantity = sold_quantity + requested_quantity WHERE id = ?;
    COMMIT;
  ELSE
    ROLLBACK;  -- 在庫不足
  END IF;
END;
```

**利点:**
- シンプル（PostgreSQL の FOR UPDATE で十分）
- 在庫超過を DB レベルで防止

**欠点:**
- 高トラフィック時はロック争合が発生 → レスポンス遅延

---

#### 方法2: 楽観的ロック（スケーラブル・複雑）

```sql
UPDATE ticket_types 
  SET sold_quantity = sold_quantity + ?, 
      version = version + 1
  WHERE id = ? AND version = ?;
```

Spring Data JPA の `@Version` で自動対応可能

**利点:**
- ロック争合がない → 高スループット

**欠点:**
- リトライロジック必要 → コード複雑化

---

**推奨:**
初期段階は**方法1（DB レベルロック）** でシンプルに実装
トラフィック増加時に必要に応じて**方法2**へ移行

---

## 6. インデックス設計の全体

### パフォーマンスを考慮したインデックス一覧

| テーブル | インデックス | 理由 |
|---------|-----------|------|
| users | email, uuid, status | ログイン（email）、API参照（uuid）、ユーザーフィルタ |
| user_profiles | user_id, fan_level | プロフ取得、ファンレベル別抽出 |
| events | event_date, status, artist_name | 日付ソート、イベント検索フィルタ |
| ticket_types | event_id, status | イベント別チケット取得、在庫状態フィルタ |
| reservations | user_id, status, expires_at, uuid | ユーザー予約取得、期限切れバッチ、API参照 |

---

## 7. データ初期化・マイグレーション戦略

### 7.1 Flyway による スキーマ管理

```bash
backend/auth-service/
  └─ src/main/resources/db/migration/
     ├─ V1__Create_users_table.sql
     └─ V2__Create_refresh_tokens_table.sql

backend/ticket-service/
  └─ src/main/resources/db/migration/
     ├─ V1__Create_events_table.sql
     ├─ V2__Create_ticket_types_table.sql
     ├─ V3__Create_reservations_table.sql
     └─ V4__Create_audit_logs_table.sql
```

### 7.2 初期データ（DevDataInitializer）

```java
// Auth Service
INSERT INTO users (email, password_hash, status)
VALUES ('demo@example.com', 'bcrypt(...)', 'ACTIVE');

// Member Service
INSERT INTO user_profiles (user_id, nickname, favorite_member_name, fan_level)
VALUES (1, '推し活太郎', '〇〇', 'BRONZE');

// Ticket Service
INSERT INTO events (...) VALUES (...);
INSERT INTO ticket_types (...) VALUES (...);
```

---

## 8. Payment Service - `paymentdb` （支払い・決済管理）

### 8.1 Payment Service 概要

Stripe/PayPal 等の外部決済ゲートウェイと連携し、チケット購入時の決済処理・管理を担当

```
ticketdb (Ticket Service)  →  paymentdb (Payment Service)
reservation (予約)            → payments（決済履歴）
                             → orders（注文管理）
                             → payment_methods（保存された支払い方法）
                             → refunds（返金管理）
```

---

### テーブル1: `payments` - 支払い記録（Stripe/PayPal決済）

```sql
CREATE TABLE payments (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  reservation_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  amount INT NOT NULL,
  currency VARCHAR(3) NOT NULL DEFAULT 'JPY',
  payment_method VARCHAR(50) NOT NULL 
    CHECK(payment_method IN ('CREDIT_CARD', 'PAYPAL', 'BANK_TRANSFER', 'CONVENIENCE_STORE')),
  external_transaction_id VARCHAR(255) UNIQUE,
  status VARCHAR(50) NOT NULL DEFAULT 'PENDING' 
    CHECK(status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'REFUNDED', 'CANCELLED')),
  payment_details JSONB,
  fee_amount INT DEFAULT 0,
  error_code VARCHAR(50),
  error_message TEXT,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_payments_user_id ON payments(user_id);
CREATE INDEX idx_payments_reservation_id ON payments(reservation_id);
CREATE INDEX idx_payments_status ON payments(status);
CREATE INDEX idx_payments_external_transaction_id ON payments(external_transaction_id);
CREATE INDEX idx_payments_created_at ON payments(created_at);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | 支払いID | DB管理 |
| uuid | UUID | 外部公開ID | API応答・領収書用 |
| reservation_id | BIGINT | 予約ID | Ticket Service の reservations.id |
| user_id | BIGINT | ユーザーID | 支払い者 |
| amount | INT | 決済金額（円） | Stripe/PayPal への送信金額 |
| currency | VARCHAR(3) | 通貨コード | 国際化対応 |
| payment_method | VARCHAR(50) | 決済手段 | CREDIT_CARD, PAYPAL, BANK_TRANSFER等 |
| external_transaction_id | VARCHAR(255) | 外部取引ID | Stripe payment_intent_id, PayPal transaction_id |
| status | VARCHAR(50) | 決済ステータス | PENDING→PROCESSING→COMPLETED or FAILED |
| payment_details | JSONB | 決済API応答全体 | { "id": "pi_...", "charges": {...}, "status": "succeeded", ... } |
| fee_amount | INT | 手数料（円） | Stripe手数料等 |
| error_code | VARCHAR(50) | エラーコード | "card_declined", "insufficient_funds" 等 |
| error_message | TEXT | エラーメッセージ | Stripe/PayPalのエラー文言 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ、リトライ判定用 |

**ユニーク制約:**
- `uuid`: 外部公開ID
- `external_transaction_id`: Stripe等の外部システムでのID（重複決済防止）

**設計意図:**
- JSONB で Stripe/PayPal の API 応答をそのまま保存 → トラブル対応時に元データ参照可能
- `status='PROCESSING'` で決済中の状態を管理 → 重複決済防止
- `fee_amount` で実益（収入-手数料）を計算可能
- `error_code`, `error_message` で決済失敗原因を記録→リトライ戦略決定

---

### テーブル2: `payment_methods` - 保存された支払い方法

```sql
CREATE TABLE payment_methods (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  payment_method_type VARCHAR(50) NOT NULL 
    CHECK(payment_method_type IN ('CREDIT_CARD', 'PAYPAL')),
  external_method_id VARCHAR(255) NOT NULL UNIQUE,
  display_name VARCHAR(100),
  is_default BOOLEAN NOT NULL DEFAULT false,
  is_active BOOLEAN NOT NULL DEFAULT true,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_payment_methods_user_id ON payment_methods(user_id);
CREATE INDEX idx_payment_methods_is_default ON payment_methods(is_default);
CREATE INDEX idx_payment_methods_is_active ON payment_methods(is_active);
CREATE UNIQUE INDEX idx_payment_methods_user_default ON payment_methods(user_id) WHERE is_default = true;
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | 支払い方法ID | DB管理 |
| uuid | UUID | 外部公開ID | API応答用 |
| user_id | BIGINT | ユーザーID（FK） | ユーザーが保有する支払い方法 |
| payment_method_type | VARCHAR(50) | 支払い方法種別 | CREDIT_CARD, PAYPAL |
| external_method_id | VARCHAR(255) | Stripe payment_method ID | Stripe の pm_xxxxx（例：pm_1Nqx1J...） |
| display_name | VARCHAR(100) | 表示用名称 | ユーザーが指定（"My VISA", "会社カード"等） |
| is_default | BOOLEAN | デフォルト支払い方法 | チェックアウト時にデフォルト選択 |
| is_active | BOOLEAN | 有効フラグ | false=削除済み支払い方法（履歴保持） |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**✅ PCI-DSS対応の正規化：**

❌ **削除した冗長カラム（Stripeに委譲）:**
- `card_last_four` ❌
- `card_brand` ❌
- `card_exp_month` ❌
- `card_exp_year` ❌

✅ **理由：** これらは Stripe API で取得可能、DB に保存不要

**Stripe API レスポンスを活用：**
```python
# Payment Service が Stripe から取得
payment_method = stripe.PaymentMethod.retrieve('pm_xxxxx')
print(payment_method.card.brand)        # 'visa'
print(payment_method.card.last4)        # '4242'
print(payment_method.card.exp_month)    # 12
print(payment_method.card.exp_year)     # 2026
```

**ユニーク制約:**
- `uuid`: 外部公開ID
- `external_method_id`: Stripe payment_method ID（重複防止）
- `is_default` ユニークインデックス：ユーザーあたり最大1件のデフォルト

**FK設計:**
- `user_id` ON DELETE CASCADE: ユーザー削除時に支払い方法も削除

**⚠️ ビジネスルール：**
```sql
-- デフォルト支払い方法の切り替え（UPSERT）
UPDATE payment_methods SET is_default = false 
  WHERE user_id = ? AND is_default = true;

UPDATE payment_methods SET is_default = true 
  WHERE id = ? AND user_id = ?;
```

**設計意図:**
- ✅ **正規化強化**：カード情報は完全に Stripe に委譲 → DB にセンシティブデータなし
- ✅ **PCI-DSS準拠**：クレジットカード情報をDBに保存しない
- ✅ `display_name`：ユーザーが複数カード区別用（「会社クレカ」「私用VISA」など）
- ✅ `is_active=false`：削除済みも履歴保持 → 過去の支払い履歴と紐付け可能
- ✅ デフォルト支払い方法は最大1件（UNIQUE制約）

---

### テーブル3: `orders` - 注文管理

```sql
CREATE TABLE orders (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  user_id BIGINT NOT NULL,
  total_price INT NOT NULL,
  total_fee INT DEFAULT 0,
  status VARCHAR(50) NOT NULL DEFAULT 'PENDING' 
    CHECK(status IN ('PENDING', 'PAID', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLED', 'REFUNDED')),
  payment_id BIGINT REFERENCES payments(id) ON DELETE RESTRICT,
  payment_method_id BIGINT REFERENCES payment_methods(id) ON DELETE SET NULL,
  order_date TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  paid_date TIMESTAMP,
  shipped_date TIMESTAMP,
  delivered_date TIMESTAMP,
  cancellation_reason VARCHAR(255),
  notes TEXT,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_orders_user_id ON orders(user_id);
CREATE INDEX idx_orders_status ON orders(status);
CREATE INDEX idx_orders_order_date ON orders(order_date);
CREATE INDEX idx_orders_payment_id ON orders(payment_id);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | 注文ID | DB管理 |
| uuid | UUID | 外部公開ID | 注文追跡用URL等 |
| user_id | BIGINT | ユーザーID | 注文者 |
| total_price | INT | 合計金額（商品代） | チケット代の合計 |
| total_fee | INT | 手数料合計 | 配送料+決済手数料 |
| status | VARCHAR(50) | 注文ステータス | PENDING→PAID→PROCESSING→SHIPPED→DELIVERED |
| payment_id | BIGINT | 支払いID（FK） | payments テーブルとの紐付け |
| payment_method_id | BIGINT | 支払い方法ID | payment_methods の参照 |
| order_date | TIMESTAMP | 注文日時 | チェックアウト完了日時 |
| paid_date | TIMESTAMP | 支払い日時 | 決済完了日時 |
| shipped_date | TIMESTAMP | 発送日時 | 物流側で記録 |
| delivered_date | TIMESTAMP | 配達完了日時 | 配達確認日時 |
| cancellation_reason | VARCHAR(255) | キャンセル理由 | ユーザーがキャンセル時の理由 |
| notes | TEXT | 備考 | カスタマーサポート用メモ |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**FK設計:**
- `payment_id` ON DELETE RESTRICT: 決済記録があれば注文削除禁止（監査目的）
- `payment_method_id` ON DELETE SET NULL: 支払い方法削除時も注文は保持

**設計意図:**
- `total_price` と `total_fee` を分離（利益計算が容易）
- ステータス遷移を明確に（PENDING → PAID → SHIPPED → DELIVERED）
- 配送予定がない場合（QRコード配信のみ）は PAID で最終状態

---

### テーブル4: `order_items` - 注文内訳

```sql
CREATE TABLE order_items (
  id BIGSERIAL PRIMARY KEY,
  order_id BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
  reservation_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  quantity INT NOT NULL CHECK(quantity > 0),
  unit_price INT NOT NULL,
  total_price INT NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_order_items_order_id ON order_items(order_id);
CREATE INDEX idx_order_items_reservation_id ON order_items(reservation_id);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | アイテムID | DB管理 |
| order_id | BIGINT | 注文ID（FK） | 所属注文 |
| reservation_id | BIGINT | 予約ID | Ticket Service の reservations.id |
| ticket_type_id | BIGINT | チケットタイプID | チケット種別（VIP等） |
| quantity | INT | 数量 | 購入枚数 |
| unit_price | INT | 単価 | 購入時点でのチケット価格（価格変更後も履歴保持） |
| total_price | INT | 小計 | quantity × unit_price |
| created_at | TIMESTAMP | 作成日時 | 注文作成時刻 |

**FK設計:**
- `order_id` ON DELETE CASCADE: 注文削除時にアイテムも削除

**設計意図:**
- 1注文に複数チケットタイプを含める場合に対応
- `unit_price` を保存 → 後で価格変更されても買った時点の価格を記録
- `quantity > 1` 購入に対応（5枚セットまとめ買い等）

---

### テーブル5: `refunds` - 返金管理

```sql
CREATE TABLE refunds (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
  payment_id BIGINT NOT NULL REFERENCES payments(id) ON DELETE RESTRICT,
  order_id BIGINT REFERENCES orders(id) ON DELETE SET NULL,
  user_id BIGINT NOT NULL,
  amount INT NOT NULL CHECK(amount > 0),
  reason VARCHAR(255) NOT NULL,
  refund_deadline TIMESTAMP NOT NULL,
  external_refund_id VARCHAR(255) UNIQUE,
  status VARCHAR(50) NOT NULL DEFAULT 'PENDING' 
    CHECK(status IN ('PENDING', 'APPROVED', 'PROCESSING', 'COMPLETED', 'FAILED', 'CANCELLED', 'EXPIRED')),
  refund_details JSONB,
  approved_by BIGINT REFERENCES users(id) ON DELETE SET NULL,
  approved_at TIMESTAMP,
  version BIGINT NOT NULL DEFAULT 1,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_refunds_payment_id ON refunds(payment_id);
CREATE INDEX idx_refunds_user_id ON refunds(user_id);
CREATE INDEX idx_refunds_status ON refunds(status);
CREATE INDEX idx_refunds_refund_deadline ON refunds(refund_deadline);
CREATE INDEX idx_refunds_created_at ON refunds(created_at);
```

**カラム説明:**

| カラム | 型 | 説明 | 理由 |
|--------|-----|------|------|
| id | BIGSERIAL | 返金ID | DB管理 |
| uuid | UUID | 外部公開ID | 返金追跡用 |
| payment_id | BIGINT | 支払いID（FK） | 返金対象の決済 |
| order_id | BIGINT | 注文ID | 関連する注文（注文削除時も返金記録は保持） |
| user_id | BIGINT | ユーザーID | 返金受取人 |
| amount | INT | 返金金額 | 部分返金に対応、CHECK で正数のみ |
| reason | VARCHAR(255) | 返金理由 | "CUSTOMER_REQUEST", "CANCELLATION", "PAYMENT_ERROR" 等 |
| refund_deadline | TIMESTAMP | 返金申請期限 | **追加**：イベント3日後が想定、期限後は申請不可 |
| external_refund_id | VARCHAR(255) | Stripe refund ID | Stripe の re_xxxxx |
| status | VARCHAR(50) | 返金ステータス | **改善**：PENDING→APPROVED→PROCESSING→COMPLETED |
| refund_details | JSONB | Stripe返金API応答 | 外部API応答の完全記録 |
| approved_by | BIGINT | 承認者ID | 管理者（システム返金申請時は NULL） |
| approved_at | TIMESTAMP | 承認日時 | 返金承認日時 |
| version | BIGINT | 楽観的ロック版 | **追加**：返金処理の競合検知 |
| created_at / updated_at | TIMESTAMP | 作成・更新日時 | 監査ログ |

**⚠️ ステータス遷移（ビジネスルール）:**
```
PENDING (申請中, 返金期限内のみ)
  ├─→ [管理者が確認・承認] APPROVED
  ├─→ [返金期限超過] EXPIRED（自動）← 申請不可
  └─→ [ユーザーが申請キャンセル] CANCELLED

APPROVED (承認済み)
  ├─→ [Stripe API呼び出し中] PROCESSING
  └─→ [Stripe処理中のエラー] FAILED

PROCESSING (処理中)
  ├─→ [完了] COMPLETED ← 最終状態
  └─→ [エラー] FAILED ← 最終状態

EXPIRED / CANCELLED ← 最終状態
```

**ユニーク制約:**
- `uuid`: 外部公開ID
- `external_refund_id`: Stripe refund ID（重複返金防止）

**FK設計:**
- `payment_id` ON DELETE RESTRICT: 決済削除禁止（返金履歴が重要）
- `approved_by` ON DELETE SET NULL: 管理者削除時も返金記録は保持

**⚠️ 返金申請のビジネスルール：**

```sql
-- 返金申請を作成できるのは、返金期限内のみ
INSERT INTO refunds (payment_id, user_id, amount, reason, refund_deadline, status)
SELECT 
  p.id, 
  p.user_id, 
  p.amount,
  'CUSTOMER_REQUEST',
  (SELECT event_end_date + INTERVAL '3 days' FROM events e 
   WHERE e.id = (SELECT event_id FROM ticket_types WHERE id = ...)),
  'PENDING'
FROM payments p
WHERE p.id = ? 
  AND p.status = 'COMPLETED'
  AND NOW() < (refund_deadline)  -- 返金期限チェック
RETURNING *;
```

**スケジューラーが定期実行：**
```sql
-- 返金期限切れを自動マーク
UPDATE refunds 
  SET status = 'EXPIRED', updated_at = NOW()
  WHERE status = 'PENDING' AND refund_deadline < NOW();
```

**設計意図:**
- ✅ `refund_deadline` **追加**：「イベント3日後まで返金可」ルール実装
- ✅ `version` **追加**：返金ステータス更新時の競合検知
- ✅ `status` **改善**：PENDING→APPROVED→PROCESSING→COMPLETED の明確な遷移
- ✅ `EXPIRED` ステータス：期限切れ自動マーク → ユーザーが期限を超えて申請不可
- ✅ 部分返金に対応（全額返金と異なる金額）
- ✅ Stripe返金API応答を JSONB で保存 → トラブルシューティング可能

---

## 9. Settlement Service - `settlementdb` （決済・入金管理）

新規サービス: 売上管理・手数料計算・アーティスト/会場への入金処理

```sql
CREATE TABLE settlement_balances (
  id BIGSERIAL PRIMARY KEY,
  user_id BIGINT NOT NULL UNIQUE,
  total_revenue INT DEFAULT 0,
  total_fees INT DEFAULT 0,
  total_payouts INT DEFAULT 0,
  pending_amount INT DEFAULT 0,
  next_payout_date TIMESTAMP,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE settlement_transactions (
  id BIGSERIAL PRIMARY KEY,
  settlement_id BIGINT NOT NULL REFERENCES settlement_balances(id) ON DELETE CASCADE,
  transaction_type VARCHAR(50) NOT NULL 
    CHECK(transaction_type IN ('PAYMENT', 'REFUND', 'FEE', 'PAYOUT')),
  amount INT NOT NULL,
  related_payment_id BIGINT,
  related_refund_id BIGINT,
  description TEXT,
  transaction_date TIMESTAMP NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_settlement_transactions_settlement_id ON settlement_transactions(settlement_id);
CREATE INDEX idx_settlement_transactions_transaction_date ON settlement_transactions(transaction_date);
```

---

## 10. SQL 定義ファイル一覧（Flyway マイグレーション）

### auth-service (authdb)
- `V1__Create_users_table.sql`
- `V2__Create_refresh_tokens_table.sql`
- `V3__Create_password_resets_table.sql` ← パスワードリセット機能
- `V4__Create_email_verifications_table.sql` ← メール認証フロー
- `V5__Create_device_tokens_table.sql` ← iOS/Android Push通知
- `V6__Create_user_blocks_table.sql` ← ユーザーブロック/削除機能
- `V7__Create_rate_limit_logs_table.sql` ← レート制限
- `V8__Create_app_versions_table.sql` ← バージョン管理

### ticket-service (ticketdb)
- `V1__Create_events_table.sql`
- `V2__Create_ticket_types_table.sql`
- `V3__Create_reservations_table.sql`
- `V4__Create_audit_logs_table.sql`
- `V5__Create_event_scrapings_table.sql` ← イベント情報スクレイピング
- `V6__Create_qr_codes_table.sql` ← QRコード・チケット

### member-service (memberdb)
- `V1__Create_user_profiles_table.sql`

### payment-service (paymentdb) ← 新規サービス
- `V1__Create_payments_table.sql` ← Stripe/PayPal決済
- `V2__Create_payment_methods_table.sql` ← 保存された支払い方法
- `V3__Create_orders_table.sql` ← 注文管理
- `V4__Create_order_items_table.sql` ← 注文内訳
- `V5__Create_refunds_table.sql` ← 返金管理

### settlement-service (settlementdb) ← 新規サービス
- `V1__Create_settlement_balances_table.sql` ← 売上管理
- `V2__Create_settlement_transactions_table.sql` ← 決済明細

---

## 11. 機能別テーブルマッピング

各追加実装機能に対応するテーブルを明確に記載

| 機能 | 対象テーブル | 主要カラム | 説明 |
|-----|-----------|---------|------|
| **パスワードリセット機能** | `password_resets` | token_hash, expires_at, used_at | 忘れたときのリセットトークン管理、一度のみ使用可 |
| **メール認証フロー** | `email_verifications` | token_hash, status, verified_at | 新規登録/変更時のメール確認、PENDING→VERIFIED遷移 |
| **デバイストークン管理** | `device_tokens` | device_token, device_type, is_active | iOS/AndroidのAPNs用トークン、複数デバイス対応 |
| **iOS Push通知API** | `device_tokens` | device_type='iOS', last_used_at | APNsエンドポイントの呼び出し対象管理 |
| **バージョン確認エンドポイント** | `app_versions` | version, is_required, platform | 強制更新判定、プラットフォーム別管理 |
| **レート制限（DDoS対策）** | `rate_limit_logs` | ip_address, window_start/end, is_limited | API呼び出し制限、IP/ユーザー単位で追跡 |
| **ユーザーブロック/削除機能** | `user_blocks` | status, blocked_reason, unblocked_at | サポート対応でのブロック、論理削除対応 |
| **スクレイピング（推しDJ情報収集）** | `event_scrapings` | external_source, artist_info, sync_status | 外部イベント情報API取得、JSONB で柔軟な保存 |
| **Stripe決済API** | `payments` | amount, external_transaction_id, payment_details | クレジットカード決済、Stripe連携 |
| **支払い方法保存** | `payment_methods` | external_method_id, card_last_four, is_default | クレカ保存機能、複数支払い方法対応 |
| **QRコード・チケット** | `qr_codes` | qr_code_data, status, used_at | オフライン入場対応、二重スキャン検知 |
| **注文管理** | `orders` | total_price, status, paid_date | チケット購入→入場までのライフサイクル管理 |
| **支払い履歴** | `orders`, `order_items` | order_date, paid_date, status | ユーザーの購入履歴表示、収支報告 |
| **返金管理** | `refunds` | amount, reason, external_refund_id, approved_by | 返金申請→承認→実行の全工程記録 |

---

## 12. トランザクション・同時実行制御の追加考慮

### 12.1 決済トランザクション（Payment Service）

**シナリオ:** ユーザーが支払い確定を押下 → Stripe API呼び出し → DB更新

```sql
BEGIN TRANSACTION;
  -- 1. payment レコード作成（PENDING状態）
  INSERT INTO payments (...) VALUES (...) RETURNING id;
  
  -- 2. Stripe API 呼び出し（トランザクション外）
  -- 3. 結果に応じて status 更新
  UPDATE payments SET status = 'COMPLETED', external_transaction_id = '...'
    WHERE id = ? AND status = 'PENDING';
  
  -- 4. order 作成、reservation ステータス更新
  INSERT INTO orders (...) VALUES (...);
  UPDATE reservations SET status = 'CONFIRMED' WHERE id = ?;
  
  -- 5. Member Service 通知（非同期メッセージキュー）
  COMMIT;
END;
```

**ポイント:**
- Stripe API 呼び出しは DB トランザクション外（API失敗時のDB状態不整合防止）
- `INSERT + UPDATE` で Idempotent（同じリクエスト2回=結果は同じ）
- 失敗時は status=FAILED で記録、リトライ対応

### 12.2 返金トランザクション

```sql
BEGIN TRANSACTION;
  -- 1. refund レコード作成（PENDING）
  INSERT INTO refunds (...) VALUES (...);
  
  -- 2. Stripe refund API 呼び出し
  -- 3. 成功 → status = COMPLETED
  UPDATE refunds SET status = 'COMPLETED', external_refund_id = '...' 
    WHERE id = ?;
  
  -- 4. order ステータスを REFUNDED に更新
  UPDATE orders SET status = 'REFUNDED' WHERE id = ?;
  
  -- 5. 在庫戻す（チケット再販売可能に）
  UPDATE ticket_types SET sold_quantity = sold_quantity - ? WHERE id = ?;
  
  COMMIT;
END;
```

---

## 13. 設計の見直しチェックリスト

### 全般
- [x] スケーラビリティ: シャーディング可能か？
  - ユーザーID でシャーディング可能（各シャード がユーザーの全データを持つ）
  - ticket-service は event_id でシャーディング可能
- [x] パフォーマンス: 各クエリが O(1) or O(log n) か？
  - インデックスカバレッジを設計（WHERE + ORDER BY を網羅）
  - JOIN は最小限（サービス間は参照値のみ）
- [x] 一貫性: ACID特性は保証されるか？
  - PostgreSQL で強い ACID 特性確保
  - FK 制約で参照整合性
- [x] 監査性: 重要な変更が記録されるか？
  - created_at/updated_at をすべてのテーブルに配置
  - audit_logs, refund_details(JSONB) で決済履歴完全記録
- [x] セキュリティ: 個人情報の適切な管理か？
  - password_hash: bcrypt or scrypt で一方向ハッシュ
  - token_hash: DB に本体なし、ハッシュのみ保存
  - card_last_four のみ表示、Stripe に実カード保管
  - rate_limit_logs で不正検知
- [x] 拡張性: 新機能追加時に既存テーブル変更が少ないか？
  - JSONB カラムで柔軟性（payment_details, refund_details, artist_info など）
  - status CHECK制約 で拡張時の変更最小限
  - テーブル追加 vs カラム追加のバランス

### セキュリティ強化
- [x] 個人データ最小限化: 必須情報のみ保存か？
  - カード情報は Stripe に委譲
  - IP address は 30日後削除対象
- [x] 外部参照の一貫性: API連携時の参照方法
  - `external_transaction_id` で Stripe側でも検索可能
  - ハッシュ値で original token を保護

### 実装準備
- [ ] Flyway マイグレーション SQL ファイル作成
- [ ] DevDataInitializer に auth-service テストデータ追加
- [ ] Docker Compose で Postgres 立ち上げ設定
- [ ] application.yml で JDBC URL を H2 → Postgres に変更
- [ ] JPA Entity クラス生成（新テーブル）
- [ ] Spring Security 設定で rate_limit_logs 活用
- [ ] Stripe SDK 統合（payment-service)
- [ ] 非同期メッセージキュー設定（RabbitMQ/Kafka）

---

## 14. 設計改善サマリー（一貫性・正規化・運用性・競合対策・ビジネスルール）

### 14.1 一貫性の改善 ✅

| 項目 | 改善前 | 改善後 | 効果 |
|------|------|------|------|
| キャッシュ管理 | user_profiles.total_spent_amount が orders と重複 | **キャッシュと正規化テーブルを明記** → 同期ロジック詳細化 | 整合性ロジックが明確 |
| 在庫管理 | events.reserved_count と reservations が不整合 | **reserved_count 削除** → ticket_types.sold_quantity に統一 | 単一情報源の原則を実装 |
| 監査ログ | reservation_audit_logs が限定的 | refunds.approved_by, version カラムで完全追跡 | 重要操作の全履歴記録 |

### 14.2 正規化の改善 ✅

| テーブル | 改善 | 効果 |
|---------|-----|------|
| **payment_methods** | card_last_four, card_brand, card_exp_month/year **削除** → Stripe に完全委譲 | PCI-DSS準拠、DB から センシティブデータ排除 |
| **user_profiles** | DECIMAL→INT 統一、キャッシュを明記 | 金額型統一、一貫性強化 |
| **ticket_types** | reserved_count 削除 → sold_quantity に集約 | 単一情報源 |
| **reservations** | used_at, cancellation_deadline 追加 | ライフサイクル管理の完全化 |

**3NF以上への準拠確認：**
- ✅ 非キー属性が候補キー全体に依存（テーブルごとに主キー明確）
- ✅ 非キー属性間の関数従属がない（冗長性排除）
- ✅ 外部キー参照の整合性（ON DELETE ルール明記）

### 14.3 運用性の改善 ✅

| 観点 | 改善 | 効果 |
|------|-----|------|
| **削除ルール** | ON DELETE ルールを明確化（CASCADE/RESTRICT/SET NULL） | 削除時の整合性保証、監査履歴保持 |
| **楽観的ロック** | version カラムを全主要テーブルに追加 | 競合検知、リトライ対応可能 |
| **時系列管理** | created_at, updated_at, _deadline, _at を統一 | バッチ処理の開始ポイント明確化 |
| **ユーザー削除** | 論理削除 + status='DELETED' で復旧対応 | GDPRの「忘れられる権利」対応可能 |

**削除フロー例（ユーザー削除）:**
```sql
-- Step1: ユーザー論理削除
UPDATE users SET status = 'DELETED', deleted_at = NOW() 
WHERE id = ?;

-- Step2: 関連データの削除ルール（ON DELETE）が自動実行
--   - refresh_tokens: CASCADE（削除）
--   - device_tokens: CASCADE（削除）
--   - password_resets: CASCADE（削除）
--   - payment_methods: CASCADE（削除）
--   - orders: 存続（user_id は参照値、FK なし）
```

### 14.4 競合対策の改善 ✅

| テーブル | 競合対策 | 実装方法 |
|---------|--------|--------|
| **events** | バージョン管理 | version +1, WHERE ... AND version = ? |
| **ticket_types** | 在庫更新の競合検知 | version +1, WHERE sold_quantity + ? <= max_quantity |
| **reservations** | キャンセル時の競合検知 | version +1, WHERE status = 'CONFIRMED' AND cancellation_deadline > NOW() |
| **user_profiles** | プロフィール編集の競合 | version +1 |
| **refunds** | 返金ステータス更新の競合 | version +1 |

**楽観的ロック実装例（在庫確保）:**
```sql
UPDATE ticket_types
  SET sold_quantity = sold_quantity + ?,
      version = version + 1
  WHERE id = ? 
    AND version = ? 
    AND (sold_quantity + ?) <= max_quantity
  RETURNING *;
-- RETURNING 結果が0 = 競合 or 在庫不足 → リトライ
```

### 14.5 ビジネスルール実装 ✅

| ルール | 実装箇所 | 詳細 |
|------|--------|------|
| **チケット販売上限** | ticket_types.max_quantity + CHECK制約 | sold_quantity <= max_quantity |
| **予約有効期限** | reservations.expires_at | 決済期限10分、期限超過で EXPIRED |
| **キャンセル不可期限** | reservations.cancellation_deadline | イベント7日前までキャンセル可、以降は不可 |
| **返金申請期限** | refunds.refund_deadline | イベント3日後まで申請可、以降は EXPIRED |
| **支払いステータス遷移** | payments.status + CHECK制約 | PENDING→PROCESSING→COMPLETED→REFUNDED |
| **ファンレベル自動昇格** | user_profiles.fan_level | total_spent_amount ≥ 50万円で PLATINUM |
| **デバイストークン有効期限** | device_tokens.last_used_at | 30日以上更新なしは削除対象 |
| **デフォルト支払い方法** | payment_methods (UNIQUE INDEX) | ユーザーあたり最大1件 |

**ビジネスルール検証クエリ例：**
```sql
-- キャンセル可能か確認
SELECT id FROM reservations
WHERE id = ? 
  AND status = 'CONFIRMED'
  AND cancellation_deadline > NOW()  -- ルール：イベント7日前まで
  LIMIT 1;

-- 返金申請可能か確認
SELECT id FROM payments p
JOIN refunds r ON p.id = r.payment_id
WHERE p.id = ?
  AND p.status = 'COMPLETED'
  AND r.refund_deadline > NOW()  -- ルール：イベント3日後まで
  AND r.status = 'PENDING'
  LIMIT 1;
```

### 14.6 キャッシュ・非正規化の管理

以下のカラムは **キャッシュ**（正規化テーブルから集計可能）：

| テーブル | カラム | 正規化テーブル | 同期タイミング |
|---------|------|------------|-------------|
| user_profiles | total_spent_amount, ticket_count | orders, reservations | 支払い確定時（非同期） + 日次バッチ |
| ticket_types | sold_quantity | reservations | 予約確定時（非同期） + 日次バッチ |
| events | （reserved_count削除） | ticket_types | ビュー / 計算で対応 |

**同期ロジック：**
```
1. 支払い確定 → paymentdb.orders に INSERT
2. イベント発行（RabbitMQ/Kafka）
3. memberdb.member_service 受信
4. UPDATE user_profiles SET total_spent_amount = ...
5. 日次スケジューラー：実際の値と比較、乖離時は修正
```

---

**作成日**: 2026年6月26日  
**バージョン**: 2.1（一貫性・正規化・運用性改善版）  
**対象**: 全機能実装フェーズ  

**改善内容:**
- ✅ 一貫性：キャッシュと正規化テーブルを明記、監査ログ完全化
- ✅ 正規化：3NF以上、PCI-DSS準拠（カード情報削除）
- ✅ 運用性：楽観的ロック（version）、ON DELETE ルール明確化
- ✅ 競合対策：全主要テーブルに version カラム追加
- ✅ ビジネスルール：キャンセル期限、返金期限、ファンレベル昇格を実装
