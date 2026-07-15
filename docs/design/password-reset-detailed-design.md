# パスワードリセット機能 詳細設計書

- 対象システム: 推し活チケット（auth-service）
- 作成日: 2026-07-07
- バージョン: 1.0
- 関連文書: [password-reset-basic-design.md](password-reset-basic-design.md)

## 1. 実装ファイル一覧

### 新規作成

| ファイル | 種別 | 役割 |
|----------|------|------|
| `db/migration/V2__Create_password_reset_tokens_table.sql` | Flyway | `password_reset_tokens` テーブル作成 |
| `passwordreset/PasswordResetToken.java` | Entity | トークンのJPAエンティティ |
| `passwordreset/PasswordResetTokenRepository.java` | Repository | トークンの永続化 |
| `passwordreset/PasswordResetService.java` | Service | 発行・検証・パスワード更新のビジネスロジック |
| `passwordreset/PasswordResetController.java` | Controller | REST エンドポイント2本 |
| `passwordreset/PasswordResetNotifier.java` | Interface | 通知手段の抽象化 |
| `passwordreset/LoggingPasswordResetNotifier.java` | Component | 開発用通知実装（ログ出力） |
| `passwordreset/dto/PasswordResetRequest.java` | DTO | リクエスト用（email） |
| `passwordreset/dto/PasswordResetConfirmRequest.java` | DTO | 確定用（token, newPassword） |
| `passwordreset/dto/PasswordResetResponse.java` | DTO | 応答メッセージ |
| `common/MessageInfo.java` | 定数 | 成功メッセージ定数 |
| `test/.../PasswordResetApiIntegrationTest.java` | Test | 統合テスト8件 |

パッケージはすべて `com.oshikatsu.auth.passwordreset`（新しいログイン系 `auth.auth` と同じ小文字パッケージスタイルに準拠）。

### 既存変更

| ファイル | 変更内容 |
|----------|----------|
| `component/Constants.java` | パスワードリセット関連定数を追加（両コピーとも） |
| `auth/common/ErrorInfo.java` | `PASSWORD_RESET_TOKEN_INVALID` を追加 |
| `user/UserAccount.java` | `setPasswordHash()` を追加 |
| `UserService/SignupRequest.java` | `@Size(min = 12)` → `@Size(min = Constants.PASSWORD_MIN_LENGTH)` に定数化 |
| `application-dev.yml` | `app.passwordReset.resetUrlBase`（localhost:5173/reset-password） |
| `application-prod.yml` | `app.passwordReset.resetUrlBase: ${PASSWORD_RESET_URL_BASE}`（必須環境変数） |
| `src/test/resources/application-test.yml` | テスト用 resetUrlBase |

## 2. 定数定義

頻出値はすべて定数化し、マジックナンバー・マジックストリングを排除する。

### 2.1 `com.oshikatsu.component.Constants`（共有）

```java
// Password Reset
public static final long PASSWORD_RESET_TOKEN_EXPIRES_MINUTES = 30L;  // トークン有効期限
public static final int  PASSWORD_RESET_TOKEN_BYTE_LENGTH   = 32;     // 乱数バイト長(256bit)
public static final String HASH_ALGORITHM_SHA256            = "SHA-256";

// 既存を再利用
public static final int  PASSWORD_MIN_LENGTH  = 12;        // 新パスワードのバリデーション
public static final String USER_STATUS_ACTIVE = "ACTIVE";  // 対象ユーザーの状態チェック
```

### 2.2 `com.oshikatsu.auth.common.ErrorInfo`

```java
public static final String PASSWORD_RESET_TOKEN_INVALID = "トークンが無効か、有効期限が切れています";
```

### 2.3 `com.oshikatsu.auth.common.MessageInfo`（新規）

```java
public static final String PASSWORD_RESET_MAIL_SENT =
    "パスワード再設定用のメールを送信しました。メールをご確認ください";
public static final String PASSWORD_RESET_COMPLETED =
    "パスワードを再設定しました。新しいパスワードでログインしてください";
```

## 3. クラス設計

### 3.1 PasswordResetToken（Entity）

`password_reset_tokens` テーブルにマッピング。

| フィールド | 型 | 説明 |
|-----------|----|------|
| id | Long | PK（IDENTITY） |
| userId | Long | users.id への参照 |
| tokenHash | String(64) | SHA-256ハッシュ（16進） |
| expiresAt | LocalDateTime | 有効期限 |
| usedAt | LocalDateTime | 使用日時（null=未使用） |
| createdAt | LocalDateTime | 発行日時（コンストラクタで設定） |

ドメインメソッド:
- `isExpired(LocalDateTime now)` — `now.isAfter(expiresAt)`
- `isUsed()` — `usedAt != null`
- `markUsed(LocalDateTime now)` — 使用済み化

### 3.2 PasswordResetTokenRepository

```java
Optional<PasswordResetToken> findByTokenHash(String tokenHash);
void deleteByUserId(Long userId);
```

### 3.3 PasswordResetService

#### requestReset(String email) — `@Transactional`

```
1. users.findByEmail(email) でユーザー検索
2. 見つからない、または status != ACTIVE → 何もせず正常終了（列挙攻撃対策）
3. tokens.deleteByUserId(userId) — 既存トークンを全削除
4. SecureRandom で 32 バイト生成 → Base64URL(パディングなし) = 生トークン
5. 生トークンの SHA-256 ハッシュと有効期限(now+30分)で PasswordResetToken を保存
6. notifier.sendResetLink(email, 生トークン) で通知
```

#### confirmReset(String rawToken, String newPassword) — `@Transactional`

```
1. rawToken を SHA-256 ハッシュ化して findByTokenHash で検索
   → 不存在なら 400 (PASSWORD_RESET_TOKEN_INVALID)
2. isUsed() または isExpired(now) → 400 (同上)
3. userId でユーザー取得、status != ACTIVE → 400 (同上)
   ※失敗理由は区別せず同一メッセージ（情報漏洩防止）
4. user.setPasswordHash(passwordEncoder.encode(newPassword)) — BCrypt
5. token.markUsed(now)
6. JPA のダーティチェックで両エンティティが同一トランザクション内で更新される
```

### 3.4 PasswordResetController

| メソッド | マッピング | ステータス | 処理 |
|----------|-----------|-----------|------|
| `request` | `POST /api/auth/password-reset/request` | 202 | `requestReset()` → `MessageInfo.PASSWORD_RESET_MAIL_SENT` |
| `confirm` | `POST /api/auth/password-reset/confirm` | 200 | `confirmReset()` → `MessageInfo.PASSWORD_RESET_COMPLETED` |

SecurityConfig の既存ルール `/api/auth/**` permitAll に含まれるため、Security 設定の変更は不要。

### 3.5 PasswordResetNotifier / LoggingPasswordResetNotifier

```java
public interface PasswordResetNotifier {
  void sendResetLink(String email, String rawToken);
}
```

- `LoggingPasswordResetNotifier`（`@Component`）: `app.passwordReset.resetUrlBase` を注入し、
  `[DEV] password reset link for {email}: {resetUrlBase}?token={rawToken}` を INFO ログに出力。
- 本番移行時: メール送信実装（`@Profile("prod")` 等）を追加し、生トークンのログ出力を廃止する。

## 4. DTO・バリデーション

| DTO | フィールド | バリデーション |
|-----|-----------|---------------|
| PasswordResetRequest | email | `@Email @NotBlank` |
| PasswordResetConfirmRequest | token | `@NotBlank` |
| | newPassword | `@NotBlank @Size(min = Constants.PASSWORD_MIN_LENGTH)` |
| PasswordResetResponse | message | — |

バリデーション違反は Spring 標準の 400 応答。

## 5. エラーハンドリング

| ケース | HTTP | メッセージ |
|--------|------|-----------|
| email 形式不正 / 空 | 400 | Bean Validation 標準 |
| newPassword 12文字未満 / 空 | 400 | Bean Validation 標準 |
| トークン不存在 | 400 | `PASSWORD_RESET_TOKEN_INVALID` |
| トークン期限切れ | 400 | `PASSWORD_RESET_TOKEN_INVALID` |
| トークン使用済み | 400 | `PASSWORD_RESET_TOKEN_INVALID` |
| 対象ユーザーが非ACTIVE | 400 | `PASSWORD_RESET_TOKEN_INVALID` |
| 未登録メールでのリクエスト | **202** | 正常応答と同一（列挙攻撃対策） |

## 6. テスト設計（PasswordResetApiIntegrationTest）

H2(PostgreSQLモード) + Flyway + MockMvc。`@Primary` のテスト用 Notifier で発行トークンをキャプチャする。

| # | テスト | 観点 |
|---|--------|------|
| 1 | request_returnsAcceptedForUnknownEmail | 未登録メールでも202（列挙攻撃対策） |
| 2 | request_doesNotIssueTokenForInactiveUser | 非ACTIVEユーザーにはトークンを発行しない |
| 3 | confirm_resetsPasswordWithValidToken | 正常系: 新PWでログイン可・旧PWで不可 |
| 4 | confirm_rejectsReusedToken | 使用済みトークンの再利用拒否 |
| 5 | confirm_rejectsUnknownToken | 不明トークン拒否 |
| 6 | confirm_rejectsExpiredToken | 期限切れトークン拒否 |
| 7 | confirm_rejectsTooShortNewPassword | パスワード最小長バリデーション |
| 8 | request_invalidatesPreviousToken | 再発行で旧トークン無効化・最新のみ有効 |

実行結果: **19件全件成功**（既存11件含む、2026-07-07 時点）。

## 7. 運用・環境変数

| 環境 | 設定 |
|------|------|
| dev | `app.passwordReset.resetUrlBase: http://localhost:5173/reset-password`（application-dev.yml） |
| prod | 環境変数 `PASSWORD_RESET_URL_BASE` 必須（未設定時は起動失敗のfail-fast） |

開発時の動作確認手順:
1. `POST http://localhost:8081/api/auth/password-reset/request` に `{"email":"demo@example.com"}` を送信
2. auth-service のログから `[DEV] password reset link ...` のトークンを取得
3. `POST /api/auth/password-reset/confirm` に `{"token":"...","newPassword":"..."}` を送信
4. 新パスワードで `POST /api/auth/login` できることを確認
