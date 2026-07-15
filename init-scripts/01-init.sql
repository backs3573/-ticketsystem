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

\c authdb
GRANT ALL ON SCHEMA public TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO auth_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO auth_user;

\c memberdb
GRANT ALL ON SCHEMA public TO member_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO member_user;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO member_user;
